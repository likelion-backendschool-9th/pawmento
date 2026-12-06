import type { ReportReasonType } from "../../report/api/reportApi.ts";

// 관리자 신고 목록 API의 상태·대상 상태 값 (#92-R1, #666-R1)
export const adminReportStatuses = ["PENDING", "RESOLVED", "DISMISSED"] as const;
export type AdminReportStatus = typeof adminReportStatuses[number];
export type AdminReportTargetState = "VISIBLE" | "HIDDEN" | "DELETED" | "MISSING";

export type AdminReportRow = {
  reportId: string;
  status: AdminReportStatus;
  reasonType: ReportReasonType;
  /** UTC ISO-8601. 화면에서 한국 시간으로 바꿔 보여 준다 */
  createdAt: string;
  snapshotTitle: string | null;
  snapshotExpired: boolean;
  targetState: AdminReportTargetState;
};

export type AdminReportPage = { items: AdminReportRow[]; nextCursor: string | null };
export type AdminReportListQuery = { status: AdminReportStatus; cursor: string | null };

// 데모와 실제가 같은 목록 화면을 쓰고 진입점에서 출처만 넘긴다 (#645-R11, #666-R3)
export type AdminReportListSource = { list: (query: AdminReportListQuery) => Promise<AdminReportPage> };
