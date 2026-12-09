"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import type { AdminReportListQuery } from "../types/adminReport";
import { parseReportDetailId } from "../utils/reportDetailState";
import { parseReportListSearch, reportListSearch } from "../utils/reportListState";
import { AdminReportDetail } from "./AdminReportDetail";
import { AdminReportList } from "./AdminReportList";
import styles from "./AdminWorkspace.module.css";

// 실제 /admin/reports의 주소. 상태와 커서를 둬 새로고침·재시도에서 같은 페이지를 다시 읽고,
// 상세를 열면 신고 ID를 더한다. 데모와 같은 주소 형식이다 (#666-R1, #745-R1)
export function adminReportHref({ reportId, ...query }: AdminReportListQuery & { reportId?: string }) {
  const search = reportListSearch(query);
  if (reportId) search.set("report", reportId);
  return `/admin/reports?${search}`;
}

const loginHref = `/sign-in?returnTo=${encodeURIComponent("/admin/reports")}`;

// 실제 신고 목록과 상세. 상세는 목록 옆에 열어 목록의 커서 방문 기록을 잃지 않는다 (#666-R1, #745-R1)
export function AdminReportScreen({ onOpenMember }: { onOpenMember?: (memberId: string) => void }) {
  const { dependencies } = useApp();
  const search = useSearchParams();
  const router = useRouter();
  const query = parseReportListSearch(search) ?? { status: "PENDING" as const, cursor: null };
  const reportId = parseReportDetailId(search.get("report"));
  const listHref = adminReportHref(query);
  // 처리 저장이 끝나면 목록을 같은 상태·커서로 다시 읽는다. 커서 방문 기록과 열린 상세는 그대로다 (#746-R2)
  const [listRefresh, setListRefresh] = useState(0);

  // 신고 ID가 양의 Long 문자열이 아니면 요청하지 않고 `report`를 뺀 주소로 바꾼다 (#745-R1)
  useEffect(() => {
    if (reportId === "invalid") router.replace(listHref, { scroll: false });
  }, [reportId === "invalid"]); // eslint-disable-line react-hooks/exhaustive-deps

  const selectedId = reportId === "invalid" ? null : reportId;
  return <div className={selectedId ? styles.dashboardGrid : undefined}>
    <AdminReportList source={dependencies.adminReports} href={adminReportHref} loginHref={loginHref} selectedId={selectedId}
      refresh={listRefresh}
      rowHref={(row) => adminReportHref({ ...query, reportId: row.reportId })} />
    {selectedId && <AdminReportDetail key={selectedId} source={dependencies.adminReports} reportId={selectedId}
      listHref={listHref} reportHref={(id) => adminReportHref({ ...query, reportId: id })} loginHref={loginHref} onOpenMember={onOpenMember} onDecided={() => setListRefresh((value) => value + 1)} />}
  </div>;
}
