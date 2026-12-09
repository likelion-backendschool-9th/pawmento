import type { ReportReasonType } from "../../report/api/reportApi.ts";
import type { AdminReportStatus } from "./adminReport.ts";

// 관리자 회원 기본 조회 (#665-R1·R2)와 소유 수·관련 신고 (#748-R1·R2)
export const adminMemberStatuses = ["ACTIVE", "WITHDRAWN"] as const;
export type AdminMemberStatus = typeof adminMemberStatuses[number];

/** 실제 API로 보내는 조회 조건. 회원 ID는 JavaScript 숫자로 바꾸지 않고 십진 문자열 그대로 보낸다 */
export type AdminMemberLookup = { memberId: string } | { nickname: string; tag: string };

/** API 응답. createdAt은 UTC ISO-8601이다 */
export type AdminMember = {
  memberId: string;
  nickname: string;
  tag: string;
  createdAt: string;
  status: AdminMemberStatus;
  /** 직접 소유한 반려동물 수. 가족으로만 참여한 반려동물은 세지 않는다 (#748-R1) */
  ownedPetCount: number;
};

/** 화면에 보이는 행. createdAt은 한국 시간 `2026.12.05 14:02`로 바꾼 값이다 */
export type AdminMemberRow = AdminMember;

// 데모와 실제가 같은 검색 화면을 쓰고 진입점에서 출처만 넘긴다. 입력 규칙도 출처가 정한다:
// 실제는 숫자 회원 ID와 마지막 `#` 기준 닉네임·태그, 데모는 `예시-101` 표기도 받는다 (#665-R2)
export type AdminMemberSource<Q, R extends AdminMemberRow = AdminMemberRow> = {
  /** 형식이 맞지 않으면 null이고 화면은 요청하지 않는다 */
  parse: (input: string) => Q | null;
  /** 찾지 못하면 NOT_FOUND, 입력 오류면 VALIDATION 코드의 ApplicationError를 던진다 */
  lookup: (query: Q) => Promise<R>;
};

export const memberReportRelations = ["REPORTER", "TARGET_AUTHOR"] as const;
export type MemberReportRelation = typeof memberReportRelations[number];

/** 관련 신고 한 줄 (#748-R2). 시각은 UTC ISO-8601이고 processedAt은 처리 전이면 null이다 */
export type AdminMemberReportItem = {
  reportId: string;
  relation: MemberReportRelation;
  status: AdminReportStatus;
  reasonType: ReportReasonType;
  createdAt: string;
  processedAt: string | null;
};

export type AdminMemberReportPage = { items: AdminMemberReportItem[]; nextCursor: string | null };
/** 커서가 null이면 첫 페이지다. 회원 ID와 커서는 주소에 두지 않고 본문으로 보낸다 */
export type AdminMemberReportQuery = { memberId: string; cursor: string | null };

// 데모와 실제가 같은 이력 표를 쓰고 진입점에서 출처만 넘긴다 (#748-R3). 401·403은 UNAUTHORIZED·FORBIDDEN 코드로 던진다
export type AdminMemberReportSource = { listReports: (query: AdminMemberReportQuery) => Promise<AdminMemberReportPage> };

/** 전체 회원 목록 한 줄 (#748-R4). 기본 조회 응답에서 소유 수를 뺀 값이고 createdAt은 UTC ISO-8601이다 */
export type AdminMemberListItem = Omit<AdminMember, "ownedPetCount">;
export type AdminMemberListPage = { items: AdminMemberListItem[]; nextCursor: string | null };

/** 화면에 보이는 목록 행. createdAt은 한국 시간으로 바꾼 값이다 */
export type AdminMemberListRow = AdminMemberListItem;
export type AdminMemberListRowPage = { items: AdminMemberListRow[]; nextCursor: string | null };

// 데모와 실제가 같은 목록을 쓰고 진입점에서 출처만 넘긴다 (#748-R5). 커서가 null이면 첫 페이지다.
// 401·403은 UNAUTHORIZED·FORBIDDEN 코드로 던진다
export type AdminMemberListSource = { listMembers: (cursor: string | null) => Promise<AdminMemberListRowPage> };

/**
 * 회원 이용 정지 한 건 (#1017-R4). ID는 십진 문자열, 시각은 UTC ISO-8601이다. 해제하지 않았으면 해제 칸 셋이 null이다.
 * 메일 칸은 마지막으로 보내려 한 시각, 보낸 시각, 마지막으로 보내지 못한 시각이고 아직 없으면 null이다 (#1017-R7)
 */
export type AdminMemberSuspension = {
  suspensionId: string;
  startsAt: string;
  endsAt: string;
  reason: string;
  suspendedBy: string;
  liftedAt: string | null;
  liftedBy: string | null;
  liftReason: string | null;
  noticeAttemptedAt: string | null;
  noticeSentAt: string | null;
  noticeFailedAt: string | null;
};

/** active는 지금 정지(없으면 null), items는 최근 정지부터 50건이다 (#1017-R4) */
export type AdminMemberSuspensionHistory = { active: AdminMemberSuspension | null; items: AdminMemberSuspension[] };

/** 화면에서 고르는 정지 기간 (#1017-R5). 서버는 1~365일을 받는다 */
export const memberSuspensionDays = [3, 7, 30] as const;
export type MemberSuspensionDays = typeof memberSuspensionDays[number];

/** reason은 입력한 그대로 보내고 서버가 앞뒤 공백을 지운다 (#1017-S1) */
export type AdminSuspendMember = { memberId: string; days: number; reason: string };
export type AdminSuspendResult = { suspensionId: string; mailSent: boolean };
export type AdminLiftSuspension = { memberId: string; suspensionId: string; reason: string };
/** resendInDoubt는 지난 시도의 결과를 모를 때 관리자가 중복을 감수하고 골랐을 때만 true다 (#1017-R7) */
export type AdminResendNotice = { memberId: string; suspensionId: string; resendInDoubt: boolean };
export type AdminNoticeResult = { mailSent: boolean; noticeSentAt: string | null };

// 데모와 실제가 같은 이용 정지 영역을 쓰고 진입점에서 출처만 넘긴다 (#1017-R5).
// 실패는 VALIDATION·UNAUTHORIZED·FORBIDDEN·NOT_FOUND·CONFLICT·SUSPENSION_NOTICE_IN_DOUBT·REQUEST_FAILED 코드로 던지고 서버 문구를 담는다
export type AdminMemberSuspensionSource = {
  history: (memberId: string) => Promise<AdminMemberSuspensionHistory>;
  suspend: (input: AdminSuspendMember) => Promise<AdminSuspendResult>;
  lift: (input: AdminLiftSuspension) => Promise<void>;
  resendNotice: (input: AdminResendNotice) => Promise<AdminNoticeResult>;
};
