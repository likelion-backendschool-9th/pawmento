import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { createPreviewReportSource, type PreviewReport, type ReportResolution } from "../utils/adminPreviewData";
import { parseReportListSearch } from "../utils/reportListState";
import { AdminReportList } from "./AdminReportList";
import { previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ResolveReport = (id: string, status: ReportResolution, memo: string) => void;

// 실제 /admin/reports와 같은 목록 화면에 예시 데이터 출처를 넘긴다. 상세와 처리·기각은 데모에서만 계속 제공한다 (#666-R3)
export function AdminReportPreview({ reports, resolve }: { reports: PreviewReport[]; resolve: ResolveReport }) {
  const search = useSearchParams();
  const source = useMemo(() => createPreviewReportSource(reports), [reports]);
  const query = parseReportListSearch(search) ?? { status: "PENDING" as const, cursor: null };
  const selectedId = search.get("report");
  const selected = reports.find(({ id }) => id === selectedId);
  const listHref = previewReportHref(query);

  return <div className={selectedId ? styles.dashboardGrid : undefined}>
    <AdminReportList source={source} href={(next) => previewReportHref(next)} selectedId={selectedId}
      rowHref={(row) => previewReportHref({ ...query, reportId: row.reportId })} />
    {selectedId && <section className={styles.panel} aria-labelledby="admin-report-detail">
      <div className={styles.panelHeading}>
        <h2 id="admin-report-detail">신고 상세</h2>
        <Link href={listHref} scroll={false}>신고 목록으로</Link>
      </div>
      {selected ? <ReportDetail key={selected.id} report={selected} resolve={resolve} /> : <p>해당 신고를 찾을 수 없어요.</p>}
    </section>}
  </div>;
}

function ReportDetail({ report, resolve }: { report: PreviewReport; resolve: ResolveReport }) {
  const title = useRef<HTMLHeadingElement>(null);
  const memoHeading = useRef<HTMLHeadingElement>(null);
  const focusSavedMemo = useRef(false);
  const [memoError, setMemoError] = useState("");
  useEffect(() => { title.current?.focus(); }, []);
  useEffect(() => {
    if (report.status === "대기" || !focusSavedMemo.current) return;
    focusSavedMemo.current = false;
    memoHeading.current?.focus();
  }, [report.status]);

  return <>
    <h3 ref={title} tabIndex={-1}>{report.title}</h3>
    <dl className={styles.detailList}>
      <div><dt>신고 사유</dt><dd>{report.reason}</dd></div>
      <div><dt>접수 시각</dt><dd>{report.received}</dd></div>
      <div><dt>신고 상태</dt><dd>{report.status}</dd></div>
      <div><dt>현재 대상 상태</dt><dd>{report.targetStatus}</dd></div>
    </dl>
    <div className={styles.reportSnapshot}>
      <h3>접수 당시 원문</h3>
      {report.snapshot ? <>
        <strong>{report.snapshot.title}</strong>
        <p>{report.snapshot.body}</p>
      </> : <p>보관 기간이 지나 접수 당시 원문을 볼 수 없어요.</p>}
    </div>
    {report.status === "대기" ? <form className={styles.form} onSubmit={(event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      const memo = String(form.get("memo") ?? "").trim();
      if (!memo) {
        setMemoError("처리 사유를 입력해 주세요.");
        return;
      }
      focusSavedMemo.current = true;
      resolve(report.id, form.get("status") === "기각" ? "기각" : "처리 완료", memo);
    }}>
      <label>처리 결과<select name="status">
        <option value="처리 완료">게시글 숨김</option><option>기각</option>
      </select></label>
      <label>처리 사유<textarea name="memo" required maxLength={500} rows={3} onChange={() => setMemoError("")} /></label>
      {memoError && <p className="error" role="alert">{memoError}</p>}
      <button className="button primary" type="submit">처리 결과 저장</button>
    </form> : report.memo && <div>
      <h3 ref={memoHeading} tabIndex={-1} aria-describedby="admin-report-saved-memo">처리 사유</h3>
      <p id="admin-report-saved-memo">{report.memo}</p>
    </div>}
  </>;
}
