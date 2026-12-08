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

/** 신고 상세 (#92-R2). ID는 문자열로 바꾼 값이고 시각은 UTC ISO-8601이다 */
export type AdminReportDetailItem = {
  reportId: string;
  targetId: string;
  reporterId: string;
  authorId: string;
  status: AdminReportStatus;
  reasonType: ReportReasonType;
  reasonDetail: string | null;
  createdAt: string;
  version: number;
  snapshotExpired: boolean;
  /** 보관 기간이 지나면 null이다. 만료 여부는 snapshotExpired로 판단한다 */
  snapshot: { title: string | null; body: string | null; categoryCode: string | null; targetVersion: number } | null;
  targetState: AdminReportTargetState;
  /** 대상이 없으면(MISSING) null이다 */
  targetVersion: number | null;
  processedBy: string | null;
  processedAt: string | null;
  resolutionNote: string | null;
};

// 상세도 데모와 실제가 같은 화면을 쓰고 진입점이 출처를 넘긴다 (#745-R4). 없는 신고는 NOT_FOUND 코드로 던진다
export type AdminReportDetailSource = { detail: (reportId: string) => Promise<AdminReportDetailItem> };
