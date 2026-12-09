import Link from "next/link";
import { useEffect, useReducer, useState, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { ApplicationError } from "@/lib/application/ApplicationError";
import type {
  ActivationDay, ActivationPeriod, AdminOverviewLinks, AdminOverviewSource, AdminReportSummary, OverviewErrorRow,
} from "../types/adminOverview";
import type { AdminReportRow } from "../types/adminReport";
import {
  activationDayLabel, activationRange, chartMax, formatActivationRange, sectionFailure, type Denied, type SectionResult,
} from "../utils/overviewState";
import { reportListLoad, type ReportListLoad, type ReportListLoadAction } from "../utils/reportListState";
import { ReportRows } from "./AdminReportList";
import styles from "./AdminWorkspace.module.css";

type Result<T> = Exclude<SectionResult<T>, { state: "denied" }>;

// 데모와 실제가 함께 쓰는 운영 현황. 출처와 링크만 진입점에서 받는다 (#752-R3)
export function AdminOverview({ source, links }: { source: AdminOverviewSource; links: AdminOverviewLinks }) {
  const [denied, setDenied] = useState<Denied | null>(null);
  // 401·403이면 화면 전체를 안내로 바꾸고, 구역을 내려 읽어 둔 운영 데이터를 비운다 (#752-R3)
  if (denied === "UNAUTHORIZED") return <section className={styles.panel} role="alert">
    <p>로그인한 뒤에 이용할 수 있어요.</p>
    {links.login && <Link className="button primary" href={links.login}>로그인</Link>}
  </section>;
  if (denied === "FORBIDDEN") return <section className={styles.panel}><p role="alert">관리자 권한이 필요해요.</p></section>;
  return <OverviewSections source={source} links={links} onDenied={setDenied} />;
}

// 구역마다 따로 조회한다. 조건이 바뀌면 요청 번호를 새로 붙여 이전 요청의 늦은 응답을 버린다 (#752-R1·R2)
// 401·403도 현재 요청의 결과일 때만 화면 전체에 반영한다 (#855 리뷰)
function useSection<T>(key: string, run: () => Promise<T>, onDenied: (code: Denied) => void): Result<T> | undefined {
  const [load, dispatch] = useReducer(reportListLoad<SectionResult<T>>, { key: "", request: 0 } as ReportListLoad<SectionResult<T>>);
  if (load.key !== key) dispatch({ type: "start", key } as ReportListLoadAction<SectionResult<T>>);

  useEffect(() => {
    if (load.key !== key) return;
    const { request } = load;
    run().then((value) => dispatch({ type: "settle", request, result: { state: "ready", value } }), (cause) => {
      dispatch({ type: "settle", request, result: sectionFailure(cause instanceof ApplicationError ? cause.code : "") });
    });
  }, [load.request]); // eslint-disable-line react-hooks/exhaustive-deps

  const result = load.key === key ? load.result : undefined;
  useEffect(() => {
    if (result?.state === "denied") onDenied(result.code);
  }, [result]); // eslint-disable-line react-hooks/exhaustive-deps

  // 권한 안내로 바뀌기 전 한 번의 그리기에서는 조회 중으로 둔다
  return result?.state === "denied" ? undefined : result;
}

function OverviewSections({ source, links, onDenied }: {
  source: AdminOverviewSource;
  links: AdminOverviewLinks;
  onDenied: (code: Denied) => void;
}) {
  // 기간을 고를 때 그 시점의 오늘로 from·to를 정한다. 자정을 넘겨도 다시 고르기 전까지 그대로다 (#752-R1)
  const [range, setRange] = useState(() => activationRange(source.today(), 7));
  const [attempts, setAttempts] = useState({ activation: 0, summary: 0, recent: 0 });
  const retry = (section: keyof typeof attempts) => setAttempts((current) => ({ ...current, [section]: current[section] + 1 }));

  // 다시 시도는 실패한 요청의 from·to를 그대로 쓴다
  const activation = useSection(`${range.from}:${range.to}:${attempts.activation}`,
    () => source.activation({ from: range.from, to: range.to }), onDenied);
  const summary = useSection(`${attempts.summary}`, source.summary, onDenied);
  const recent = useSection(`${attempts.recent}`, source.recentReports, onDenied);
  const errors = source.errors?.(range.period);

  const days = activation?.state === "ready" ? activation.value : undefined;
  const sum = (key: "signupCount" | "firstRecordCount") => days?.reduce((total, day) => total + day[key], 0);
  const pending = summary?.state === "ready" ? summary.value.pending : undefined;
  const failures = errors?.reduce((total, row) => total + row.failed, 0);
  const metrics = [
    { label: "신규 가입", count: sum("signupCount"), result: activation, unit: "명", caption: "조회 기간 합계", icon: "users" },
    { label: "첫 기록 저장", count: sum("firstRecordCount"), result: activation, unit: "명", caption: "일기·질문 답변 최초 저장", icon: "book" },
    { label: "처리 대기 신고", count: pending, result: summary, unit: "건", caption: "현재 처리 대기", icon: "shield" },
    ...(errors ? [{ label: "등록·사진 오류", count: failures, result: { state: "ready" } as const, unit: "건", caption: "조회 기간 중 실패", icon: "alert" }] : []),
  ];

  return <>
    <div className={styles.overviewBar}>
      <div className={styles.period}>
        <span><Icon name="calendar" size={16} /> {formatActivationRange(range)}</span>
        <div role="group" aria-label="조회 기간">
          {([7, 30] as ActivationPeriod[]).map((period) => <button key={period} type="button" aria-pressed={range.period === period}
            onClick={() => setRange(activationRange(source.today(), period))}>{period}일</button>)}
        </div>
      </div>
    </div>
    <div className={styles.metrics} data-count={metrics.length}>
      {metrics.map(({ label, count, result, unit, caption, icon }) => <div className={styles.panel} key={label}>
        <span className={styles.metricIcon} data-alert={icon === "alert" || undefined}><Icon name={icon} size={18} /></span>
        <p>{label}</p>
        {count !== undefined
          ? <strong data-alert={icon === "alert" || undefined}>{count}<small> {unit}</small></strong>
          : <p className={styles.muted}>{result ? "불러오지 못했어요" : "조회 중…"}</p>}
        <p>{caption}</p>
      </div>)}
    </div>
    <div className={styles.dashboardGrid}>
      <section className={`${styles.panel} ${styles.wide}`}>
        <h2>일별 가입과 첫 기록</h2>
        <SectionState result={activation} loading="집계를 불러오고 있어요…" failed="일시적으로 집계를 불러오지 못했어요."
          retry={() => retry("activation")}>
          {(value) => <>
            <ActivationChart days={value} />
            <p className={styles.muted}>원본 기록이 하드 삭제되면 지난 날짜의 첫 기록 수가 줄 수 있어요.</p>
          </>}
        </SectionState>
      </section>
      <section className={styles.panel}>
        <h2>처리할 일</h2>
        <div className={styles.tasks}>
          <Link href={links.pendingReports}><Icon name="shield" size={17} /> 처리 대기 신고
            <strong>{pending !== undefined ? `${pending}건` : summary ? "—" : "조회 중"}</strong><Icon name="chevron" size={14} /></Link>
          {errors && links.errors && <Link href={links.errors(range.period)}><Icon name="alert" size={17} /> 등록·사진 오류
            <strong>{failures}건</strong><Icon name="chevron" size={14} /></Link>}
        </div>
        <SectionState result={summary} loading="신고 현황을 불러오고 있어요…" failed="일시적으로 신고 현황을 불러오지 못했어요."
          retry={() => retry("summary")} heading={<h3>신고 처리 현황{summary?.state === "ready" && <small>총 {summary.value.total}건</small>}</h3>}>
          {(value) => <ReportStatus summary={value} />}
        </SectionState>
      </section>
      <section className={`${styles.panel} ${styles.wide}`}>
        <div className={styles.panelHeading}><h2 id="admin-overview-recent">최근 신고</h2>
          <Link href={links.reports}>신고 목록 <Icon name="chevron" size={14} /></Link></div>
        <SectionState result={recent} loading="최근 신고를 불러오고 있어요…" failed="일시적으로 최근 신고를 불러오지 못했어요."
          retry={() => retry("recent")}>
          {(rows) => <RecentReports rows={rows} detailHref={links.reportDetail} />}
        </SectionState>
      </section>
      {errors && <section className={styles.panel}>
        <div className={styles.panelHeading}><h2>등록·사진 오류</h2>
          {links.errors && <Link href={links.errors(range.period)}>상세 보기 <Icon name="chevron" size={14} /></Link>}</div>
        <ErrorTable rows={errors} />
      </section>}
    </div>
  </>;
}

function SectionState<T>({ result, loading, failed, retry, heading, children }: {
  result: Result<T> | undefined;
  loading: string;
  failed: string;
  retry: () => void;
  heading?: ReactNode;
  children: (value: T) => ReactNode;
}) {
  if (result?.state === "ready") return <>{heading}{children(result.value)}</>;
  return <>{heading}{!result ? <p role="status">{loading}</p> : <div role="alert">
    <p>{failed}</p>
    <button className="button primary" type="button" onClick={retry}>다시 시도</button>
  </div>}</>;
}

// 기타(unclassified)는 1 이상일 때만 더한다 (#752-R2)
function ReportStatus({ summary }: { summary: AdminReportSummary }) {
  const counts: [string, number][] = [["대기", summary.pending], ["처리 완료", summary.resolved], ["기각", summary.dismissed],
    ...(summary.unclassified > 0 ? [["기타", summary.unclassified] as [string, number]] : [])];
  return <>
    {summary.total > 0 && <div className={styles.statusBar} aria-hidden="true">
      {counts.map(([name, count]) => <span key={name} style={{ flexGrow: count }} />)}
    </div>}
    <dl className={styles.statusCounts}>
      {counts.map(([name, count]) => <div key={name}><dt>{name}</dt><dd>{count}<small> 건</small></dd></div>)}
    </dl>
  </>;
}

// 행은 신고 목록과 같은 컴포넌트로 그리고, 행 제목은 대기 목록 옆에 그 신고를 여는 링크다 (#752-R2, #745-R1)
function RecentReports({ rows, detailHref }: { rows: AdminReportRow[]; detailHref: (reportId: string) => string }) {
  if (!rows.length) return <p role="status">처리 대기 신고가 없어요.</p>;
  return <ReportRows rows={rows} labelledBy="admin-overview-recent" rowHref={(row) => detailHref(row.reportId)} />;
}

function ActivationChart({ days }: { days: ActivationDay[] }) {
  const max = chartMax(days);
  const chartX = (index: number) => 34 + index / Math.max(1, days.length - 1) * 625;
  const chartY = (value: number) => 180 - value / max * 155;
  const series = ["signupCount", "firstRecordCount"] as const;
  const last = days[days.length - 1];
  const dots = days.length <= 7;

  return <>
    <div className={styles.legend}><span>신규 가입</span><span>첫 기록 저장</span></div>
    <svg viewBox="0 0 690 207" className={styles.chart} aria-hidden="true">
      {[0, max / 2, max].map((value) => <g key={value}>
        <line x1="28" x2="665" y1={chartY(value)} y2={chartY(value)} stroke="var(--border-default)" />
        <text x="18" y={chartY(value) + 4} textAnchor="end">{value}</text>
      </g>)}
      {series.map((key, seriesIndex) => {
        const stroke = seriesIndex === 0 ? "var(--focus-ring)" : "var(--color-sage-600)";
        const points = days.map((day, i) => `${chartX(i)},${chartY(day[key])}`).join(" ");
        return <g key={key}>
          {seriesIndex === 1 && <polygon points={`${chartX(0)},180 ${points} ${chartX(days.length - 1)},180`} fill="var(--surface-subtle)" />}
          <polyline points={points} fill="none" stroke={stroke} strokeWidth="2" />
          {dots && days.map((day, i) => <circle key={day.date} cx={chartX(i)} cy={chartY(day[key])} r="3" fill="var(--surface-card)" stroke={stroke} strokeWidth="2" />)}
        </g>;
      })}
      {days.map((day, i) => (dots || i % 5 === 0 || i === days.length - 1)
        && <text key={day.date} x={chartX(i)} y="200" textAnchor="middle">{activationDayLabel(day.date)}</text>)}
    </svg>
    {last && <details className={styles.chartDetails}>
      <summary>{activationDayLabel(last.date)} · 신규 가입 {last.signupCount}명, 첫 기록 {last.firstRecordCount}명 <span>일별 데이터 표</span></summary>
      <div className={styles.tableWrap}><table>
        <thead><tr><th scope="col">날짜</th><th scope="col">신규 가입</th><th scope="col">첫 기록</th></tr></thead>
        <tbody>{days.map((day) => <tr key={day.date}><th scope="row">{activationDayLabel(day.date)}</th>
          <td>{day.signupCount}명</td><td>{day.firstRecordCount}명</td></tr>)}</tbody>
      </table></div>
    </details>}
  </>;
}

export function ErrorTable({ rows, detailed }: { rows: OverviewErrorRow[]; detailed?: boolean }) {
  return <div className={styles.tableWrap}><table>
    <thead><tr><th scope="col">단계</th><th scope="col">실패 / 완료</th><th scope="col">실패율</th>
      {detailed && <><th scope="col">오류 분류</th><th scope="col">추적 ID</th></>}</tr></thead>
    <tbody>{rows.map(({ stage, failed, completed, code, trace }) => <tr key={stage}>
      <th scope="row">{stage}</th><td>{failed} / {completed}건</td><td data-alert>{(failed / completed * 100).toFixed(1)}%</td>
      {detailed && <><td>{code}</td><td>{trace}</td></>}
    </tr>)}</tbody>
  </table></div>;
}
