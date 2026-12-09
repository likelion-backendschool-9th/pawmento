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

/** 신고 당시 글에 붙어 있던 이미지 (#865-R1). 주소는 그 신고·자산의 관리자 이미지 경로다 */
export type AdminReportSnapshotImage = { assetId: string; contentUrl: string; thumbnailUrl: string };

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
  snapshot: {
    title: string | null; body: string | null; categoryCode: string | null; targetVersion: number;
    /** 신고 당시 순서다. 이미지가 없으면 빈 배열이다 (#865-R1) */
    images: AdminReportSnapshotImage[];
  } | null;
  targetState: AdminReportTargetState;
  /** 대상이 없으면(MISSING) null이다 */
  targetVersion: number | null;
  processedBy: string | null;
  processedAt: string | null;
  resolutionNote: string | null;
};

/** 처리 결과. 게시글 숨김(RESOLVED)과 기각(DISMISSED) (#92-R3) */
export type AdminReportResolution = "RESOLVED" | "DISMISSED";

/** 처리 요청 (#746-R1). version·targetVersion은 보고 있는 상세의 값이고 note는 앞뒤 공백을 지운 메모다 */
export type AdminReportDecision = {
  resolution: AdminReportResolution;
  version: number;
  targetVersion: number | null;
  note: string;
};

// 상세도 데모와 실제가 같은 화면을 쓰고 진입점이 출처를 넘긴다 (#745-R4). 없는 신고는 NOT_FOUND 코드로 던진다.
// decide는 처리한 뒤의 상세를 돌려준다. 실패는 VALIDATION·UNAUTHORIZED·FORBIDDEN·NOT_FOUND·CONFLICT·REQUEST_FAILED 코드다 (#746-R4)
export type AdminReportDetailSource = {
  detail: (reportId: string) => Promise<AdminReportDetailItem>;
  decide: (reportId: string, decision: AdminReportDecision) => Promise<AdminReportDetailItem>;
};
