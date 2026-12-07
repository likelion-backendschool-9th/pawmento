// 관리자 회원 기본 조회 (#665-R1·R2)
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
