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
