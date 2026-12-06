import Link from "next/link";
import { Icon } from "@/components/Icon";
import { previewDays, previewErrors, reportCounts, type PreviewReport } from "../utils/adminPreviewData";
import { previewHref, previewReportDetailHref, previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type Period = 7 | 30;

export function AdminOverview({ reports, period }: { reports: PreviewReport[]; period: Period }) {
  const days = previewDays(period);
  const counts = reportCounts(reports);
  const errors = previewErrors(period);
  const failures = errors.reduce((total, row) => total + row.failed, 0);
  const metrics = [
    { label: "신규 가입", count: days.reduce((sum, day) => sum + day.signups, 0), unit: "명", caption: "조회 기간 합계", icon: "users" },
    { label: "첫 기록 저장", count: days.reduce((sum, day) => sum + day.firstRecords, 0), unit: "명", caption: "일기·질문 답변 최초 저장", icon: "book" },
    { label: "처리 대기 신고", count: counts["대기"], unit: "건", caption: "현재 처리 대기", icon: "shield" },
    { label: "등록·사진 오류", count: failures, unit: "건", caption: "조회 기간 중 실패", icon: "alert" },
  ];

  return <>
    <div className={styles.metrics}>
      {metrics.map(({ label, count, unit, caption, icon }) => <div className={styles.panel} key={label}>
        <span className={styles.metricIcon} data-alert={icon === "alert" || undefined}><Icon name={icon} size={18} /></span>
        <p>{label}</p><strong data-alert={icon === "alert" || undefined}>{count}<small> {unit}</small></strong>
        <p>{caption}</p>
      </div>)}
    </div>
    <div className={styles.dashboardGrid}>
      <section className={styles.panel}>
        <h2>일별 가입과 첫 기록</h2>
        <ActivationChart days={days} />
      </section>
      <section className={styles.panel}>
        <h2>처리할 일</h2>
        <div className={styles.tasks}>
          <Link href={previewReportHref({ status: "PENDING" })}><Icon name="shield" size={17} /> 처리 대기 신고 <strong>{counts["대기"]}건</strong><Icon name="chevron" size={14} /></Link>
          <Link href={previewHref("errors")}><Icon name="alert" size={17} /> 등록·사진 오류 <strong>{failures}건</strong><Icon name="chevron" size={14} /></Link>
        </div>
        <h3>신고 처리 현황 <small>총 {reports.length}건</small></h3>
        {reports.length > 0 && <div className={styles.statusBar} aria-hidden="true">
          {Object.entries(counts).map(([name, count]) => <span key={name} style={{ flexGrow: count }} />)}
        </div>}
        <dl className={styles.statusCounts}>
          {Object.entries(counts).map(([name, count]) => <div key={name}><dt>{name}</dt><dd>{count}<small> 건</small></dd></div>)}
        </dl>
      </section>
      <section className={styles.panel}>
        <div className={styles.panelHeading}><h2>최근 신고</h2><Link href={previewHref("reports")}>신고 목록 <Icon name="chevron" size={14} /></Link></div>
        <ReportTable reports={reports.slice(0, 3)} reportHref={previewReportDetailHref} />
      </section>
      <section className={styles.panel}>
        <div className={styles.panelHeading}><h2>등록·사진 오류</h2><Link href={previewHref("errors")}>상세 보기 <Icon name="chevron" size={14} /></Link></div>
        <ErrorTable rows={errors} />
      </section>
    </div>
  </>;
}

function ActivationChart({ days }: { days: ReturnType<typeof previewDays> }) {
  const chartX = (index: number) => 34 + index / (days.length - 1) * 625;
  const chartY = (value: number) => 180 - value / 30 * 155;
  const series = ["signups", "firstRecords"] as const;
  const last = days[days.length - 1];

  return <>
    <div className={styles.legend}><span>신규 가입</span><span>첫 기록 저장</span></div>
    <svg viewBox="0 0 690 207" className={styles.chart} aria-hidden="true">
      {[0, 10, 20, 30].map((value) => <g key={value}>
        <line x1="28" x2="665" y1={chartY(value)} y2={chartY(value)} stroke="var(--border-default)" />
        <text x="18" y={chartY(value) + 4} textAnchor="end">{value}</text>
      </g>)}
      {series.map((key, seriesIndex) => {
        const stroke = seriesIndex === 0 ? "var(--focus-ring)" : "var(--color-sage-600)";
        const points = days.map((day, i) => `${chartX(i)},${chartY(day[key])}`).join(" ");
        return <g key={key}>
          {seriesIndex === 1 && <polygon points={`${chartX(0)},180 ${points} ${chartX(days.length - 1)},180`} fill="var(--surface-subtle)" />}
          <polyline points={points} fill="none" stroke={stroke} strokeWidth="2" />
          {days.length === 7 && days.map((day, i) => <circle key={day.label} cx={chartX(i)} cy={chartY(day[key])} r="3" fill="var(--surface-card)" stroke={stroke} strokeWidth="2" />)}
        </g>;
      })}
      {days.map((day, i) => (days.length === 7 || i % 5 === 0 || i === days.length - 1)
        && <text key={day.label} x={chartX(i)} y="200" textAnchor="middle">{day.label}</text>)}
    </svg>
    <details className={styles.chartDetails}>
      <summary>{last.label} · 신규 가입 {last.signups}명, 첫 기록 {last.firstRecords}명 <span>일별 데이터 표</span></summary>
      <div className={styles.tableWrap}><table>
        <thead><tr><th scope="col">날짜</th><th scope="col">신규 가입</th><th scope="col">첫 기록</th></tr></thead>
        <tbody>{days.map((day) => <tr key={day.label}><th scope="row">{day.label}</th><td>{day.signups}명</td><td>{day.firstRecords}명</td></tr>)}</tbody>
      </table></div>
    </details>
  </>;
}

export function ReportTable({ reports, reportHref }: {
  reports: PreviewReport[];
  reportHref: (report: PreviewReport) => string;
}) {
  if (!reports.length) return <p className={styles.muted}>조건에 맞는 신고가 없어요.</p>;

  return <div className={styles.tableWrap}><table>
    <thead><tr>{["신고 대상", "신고 사유", "접수 시각", "상태"].map((label) => <th key={label} scope="col">{label}</th>)}</tr></thead>
    <tbody>{reports.map((report) => <tr key={report.id}>
      <th scope="row"><Link href={reportHref(report)} scroll={false}>{report.title}</Link>
        {!report.snapshot && <small className={styles.expired}>원문 만료</small>}</th>
      <td>{report.reason}</td><td>{report.received}</td>
      <td><span className={styles.badge} data-pending={report.status === "대기" || undefined}>{report.status}</span></td>
    </tr>)}</tbody>
  </table></div>;
}

export function ErrorTable({ rows, detailed }: { rows: ReturnType<typeof previewErrors>; detailed?: boolean }) {
  return <div className={styles.tableWrap}><table>
    <thead><tr><th scope="col">단계</th><th scope="col">실패 / 완료</th><th scope="col">실패율</th>
      {detailed && <><th scope="col">오류 분류</th><th scope="col">추적 ID</th></>}</tr></thead>
    <tbody>{rows.map(({ stage, failed, completed, code, trace }) => <tr key={stage}>
      <th scope="row">{stage}</th><td>{failed} / {completed}건</td><td data-alert>{(failed / completed * 100).toFixed(1)}%</td>
      {detailed && <><td>{code}</td><td>{trace}</td></>}
    </tr>)}</tbody>
  </table></div>;
}
