import { useSearchParams } from "next/navigation";
import { useMemo, useState } from "react";
import type { AdminReportDetailItem } from "../types/adminReport";
import { createPreviewReportSource, type PreviewReport, type ReportResolution } from "../utils/adminPreviewData";
import { parseReportListSearch } from "../utils/reportListState";
import { AdminReportDetail } from "./AdminReportDetail";
import { AdminReportList } from "./AdminReportList";
import { previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ResolveReport = (id: string, status: ReportResolution, memo: string) => void;

// 실제 /admin/reports와 같은 목록·상세 화면에 예시 데이터 출처를 넘긴다. 처리·기각 입력은 #746 전까지 데모에서만 둔다 (#666-R3, #745-R4)
export function AdminReportPreview({ reports, resolve, onOpenMember }: {
  reports: PreviewReport[];
  resolve: ResolveReport;
  onOpenMember: (memberId: string) => void;
}) {
  const search = useSearchParams();
  const source = useMemo(() => createPreviewReportSource(reports), [reports]);
  const query = parseReportListSearch(search) ?? { status: "PENDING" as const, cursor: null };
  const selectedId = search.get("report");

  return <div className={selectedId ? styles.dashboardGrid : undefined}>
    <AdminReportList source={source} href={(next) => previewReportHref(next)} selectedId={selectedId}
      rowHref={(row) => previewReportHref({ ...query, reportId: row.reportId })} />
    {selectedId && <AdminReportDetail key={selectedId} source={source} reportId={selectedId} listHref={previewReportHref(query)}
      onOpenMember={onOpenMember}>
      {(detail) => detail.status === "PENDING" && <ResolveForm detail={detail} resolve={resolve} />}
    </AdminReportDetail>}
  </div>;
}

function ResolveForm({ detail, resolve }: { detail: AdminReportDetailItem; resolve: ResolveReport }) {
  const [memoError, setMemoError] = useState("");
  return <form className={styles.form} onSubmit={(event) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const memo = String(form.get("memo") ?? "").trim();
    if (!memo) {
      setMemoError("처리 사유를 입력해 주세요.");
      return;
    }
    // 저장하면 예시 데이터가 바뀌고 상세의 처리 정보에 메모가 보이며 초점이 그리로 옮겨 간다
    resolve(detail.reportId, form.get("status") === "기각" ? "기각" : "처리 완료", memo);
  }}>
    <label>처리 결과<select name="status">
      <option value="처리 완료">게시글 숨김</option><option>기각</option>
    </select></label>
    <label>처리 사유<textarea name="memo" required maxLength={500} rows={3} onChange={() => setMemoError("")} /></label>
    {memoError && <p className="error" role="alert">{memoError}</p>}
    <button className="button primary" type="submit">처리 결과 저장</button>
  </form>;
}
