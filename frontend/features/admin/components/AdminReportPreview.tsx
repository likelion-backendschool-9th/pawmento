import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { getPreviewReportPage, reportFilters, type PreviewReport, type ReportResolution } from "../utils/adminPreviewData";
import { ReportTable } from "./AdminOverview";
import { previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ResolveReport = (id: string, status: ReportResolution, memo: string) => void;

export function AdminReportPreview({ reports, resolve }: { reports: PreviewReport[]; resolve: ResolveReport }) {
  const search = useSearchParams();
  const router = useRouter();
  const filter = reportFilters.find((option) => option === search.get("status")) ?? "전체";
  const { page, pageCount, items } = getPreviewReportPage(reports, filter, Number(search.get("page")));
  const selectedId = search.get("report");
  const selected = reports.find(({ id }) => id === selectedId);
  const listHref = previewReportHref({ filter, page });
  const changePage = (nextPage: number) => router.push(previewReportHref({ filter, page: nextPage }), { scroll: false });

  return <div className={selectedId ? styles.dashboardGrid : undefined}>
    <section className={styles.panel} aria-labelledby="admin-report-list">
      <div className={styles.panelHeading}>
        <h2 id="admin-report-list">접수된 신고</h2>
        <label>신고 상태 <select value={filter} onChange={(event) => {
          const nextFilter = reportFilters.find((option) => option === event.target.value);
          router.replace(previewReportHref({ filter: nextFilter }), { scroll: false });
        }}>
          {reportFilters.map((option) => <option key={option}>{option}</option>)}
        </select></label>
      </div>
      <ReportTable reports={items} reportHref={(reportId) => previewReportHref({ filter, page, reportId })} />
      {pageCount > 1 && <nav className={styles.reportPagination} aria-label="신고 목록 페이지">
        <button type="button" className={styles.control} disabled={page === 1} onClick={() => changePage(page - 1)}>이전 페이지</button>
        <span role="status">{page} / {pageCount} 페이지</span>
        <button type="button" className={styles.control} disabled={page === pageCount} onClick={() => changePage(page + 1)}>다음 페이지</button>
      </nav>}
    </section>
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
