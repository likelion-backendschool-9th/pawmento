import type { ActivationDay, AdminOverviewSource, AdminReportSummary } from "../types/adminOverview.ts";
import type { AdminReportListQuery, AdminReportPage } from "../types/adminReport.ts";

// 실제 /admin 운영 현황 출처. 오류 요약(#754)은 연결 전이라 넘기지 않아 화면이 접는다 (#752-R3)
export function createServerOverviewSource({ metrics, reports, today }: {
  metrics: { activation: (range: { from: string; to: string }) => Promise<ActivationDay[]> };
  reports: { summary: () => Promise<AdminReportSummary>; list: (query: AdminReportListQuery) => Promise<AdminReportPage> };
  today: () => string;
}): AdminOverviewSource {
  return {
    today,
    activation: (range) => metrics.activation(range),
    summary: () => reports.summary(),
    // 목록 API는 신고 ID 내림차순이라 대기 첫 페이지의 앞 3건이 최근 접수 순이다 (#752-R2)
    recentReports: async () => (await reports.list({ status: "PENDING", cursor: null })).items.slice(0, 3),
  };
}
