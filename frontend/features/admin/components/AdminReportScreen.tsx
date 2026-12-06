"use client";

import { useApp } from "@/app/AppProvider";
import type { AdminReportListQuery } from "../types/adminReport";
import { reportListSearch } from "../utils/reportListState";
import { AdminReportList } from "./AdminReportList";

// 실제 /admin/reports의 주소. 상태와 커서를 둬 새로고침·재시도에서 같은 페이지를 다시 읽는다 (#666-R1)
export function adminReportHref(query: AdminReportListQuery) {
  return `/admin/reports?${reportListSearch(query)}`;
}

// 실제 신고 목록. 서버 신고 API를 출처로 쓰고 상세 링크는 #745에서 연결한다 (#666-R1)
export function AdminReportScreen() {
  const { dependencies } = useApp();
  return <AdminReportList source={dependencies.adminReports} href={adminReportHref}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/reports")}`} />;
}
