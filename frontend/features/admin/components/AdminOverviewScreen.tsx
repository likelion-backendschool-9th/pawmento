"use client";

import { useMemo } from "react";
import { useApp } from "@/app/AppProvider";
import { today } from "@/lib/date";
import { createServerOverviewSource } from "../api/adminOverviewSource";
import { AdminOverview } from "./AdminOverview";
import { adminReportHref } from "./AdminReportScreen";

// 실제 /admin 운영 현황. 집계·신고 API를 출처로 쓰고 오류 요약은 #754 전까지 접는다 (#752-R3)
export function AdminOverviewScreen() {
  const { dependencies } = useApp();
  const source = useMemo(() => createServerOverviewSource({
    metrics: dependencies.adminMetrics, reports: dependencies.adminReports, today,
  }), [dependencies]);
  return <AdminOverview source={source} links={{
    reports: adminReportHref({ status: "PENDING", cursor: null }),
    pendingReports: adminReportHref({ status: "PENDING", cursor: null }),
    // 최근 신고는 대기 목록 첫 페이지에서 오므로 대기 목록 옆에 연다 (#745-R1)
    reportDetail: (reportId) => adminReportHref({ status: "PENDING", cursor: null, reportId }),
    login: `/sign-in?returnTo=${encodeURIComponent("/admin")}`,
  }} />;
}
