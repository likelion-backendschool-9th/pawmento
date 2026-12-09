import { useSearchParams } from "next/navigation";
import { useMemo } from "react";
import { createPreviewReportSource, type PreviewReport } from "../utils/adminPreviewData";
import { parseReportListSearch } from "../utils/reportListState";
import { AdminReportDetail } from "./AdminReportDetail";
import { AdminReportList } from "./AdminReportList";
import { previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

// 실제 /admin/reports와 같은 목록·상세·처리 화면에 예시 데이터 출처를 넘긴다 (#666-R3, #745-R4, #746-R4).
// 처리하면 예시 데이터가 바뀌고 출처가 새로 만들어져 목록과 상세가 다시 읽는다
export function AdminReportPreview({ reports, onChange, onOpenMember }: {
  reports: PreviewReport[];
  onChange: (reports: PreviewReport[]) => void;
  onOpenMember: (memberId: string) => void;
}) {
  const search = useSearchParams();
  const source = useMemo(() => createPreviewReportSource(reports, onChange), [reports, onChange]);
  const query = parseReportListSearch(search) ?? { status: "PENDING" as const, cursor: null };
  const selectedId = search.get("report");

  return <div className={selectedId ? styles.dashboardGrid : undefined}>
    <AdminReportList source={source} href={(next) => previewReportHref(next)} selectedId={selectedId}
      rowHref={(row) => previewReportHref({ ...query, reportId: row.reportId })} />
    {selectedId && <AdminReportDetail key={selectedId} source={source} reportId={selectedId} listHref={previewReportHref(query)}
      reportHref={(id) => previewReportHref({ ...query, reportId: id })} onOpenMember={onOpenMember} />}
  </div>;
}
