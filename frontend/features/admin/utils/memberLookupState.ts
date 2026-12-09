import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminMemberLookup, AdminMemberStatus } from "../types/adminMember.ts";

const LONG_MAX = "9223372036854775807";

// 앞자리 0 없는 1 이상 Long 최댓값 이하의 십진 문자열 (#665-R1). 숫자로 바꾸면 2^53을 넘는 값이 반올림되므로
// 길이로 먼저 비교하고, 길이가 같으면 자릿값(문자열 사전순)으로 비교한다. 입력 확인과 응답 확인이 함께 쓴다
export function isMemberIdText(value: unknown): value is string {
  return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value)
    && (value.length < LONG_MAX.length || value <= LONG_MAX);
}

export const memberStatusLabels: Record<AdminMemberStatus, string> = { ACTIVE: "정상", WITHDRAWN: "탈퇴 처리 중" };

// 실제 화면의 입력 해석 (#665-R2). 앞뒤 공백을 뺀 값이 숫자만이면 회원 ID, `#`가 있으면 마지막 `#`를 기준으로
// 앞을 닉네임, 뒤를 태그로 나눈다. 가입 규칙(#450) 전에 저장된 닉네임에는 `#`가 있을 수 있다.
// 형식이 맞지 않으면 null이고 요청하지 않는다
export function parseMemberLookup(input: string): AdminMemberLookup | null {
  const value = input.trim();
  if (/^\d+$/.test(value)) return isMemberIdText(value) ? { memberId: value } : null;
  const split = value.lastIndexOf("#");
  if (split < 0) return null;
  const nickname = value.slice(0, split);
  const tag = value.slice(split + 1);
  if (!nickname.trim() || !/^\d{4}$/.test(tag)) return null;
  return { nickname, tag };
}

export type MemberLookupFailure = "invalid" | "missing" | "error" | "unauthorized" | "forbidden";

export function lookupFailure(cause: unknown): MemberLookupFailure {
  const code = cause instanceof ApplicationError ? cause.code : "";
  return code === "NOT_FOUND" ? "missing" : code === "VALIDATION" ? "invalid"
    : code === "UNAUTHORIZED" ? "unauthorized" : code === "FORBIDDEN" ? "forbidden" : "error";
}

// 마지막으로 제출한 조건과 그 조회의 결과만 둔다. 제출할 때마다 번호를 새로 붙이고 이전 결과를 지우며,
// 이전 번호의 늦은 응답은 버린다. 다시 시도는 마지막 조건으로 새 번호를 붙인다 (#665-R2·S5)
export type MemberLookupLoad<Q, R> = {
  request: number;
  query: Q | null;
  result?: { state: "found"; member: R } | { state: MemberLookupFailure };
};
export type MemberLookupAction<Q, R> =
  | { type: "submit"; query: Q }
  | { type: "reject" }
  | { type: "close" }
  | { type: "deny"; request: number; state: "unauthorized" | "forbidden" }
  | { type: "block"; state: "unauthorized" | "forbidden" }
  | { type: "settle"; request: number; result: NonNullable<MemberLookupLoad<Q, R>["result"]> };

export function memberLookupLoad<Q, R>(state: MemberLookupLoad<Q, R>, action: MemberLookupAction<Q, R>): MemberLookupLoad<Q, R> {
  if (action.type === "submit") return { request: state.request + 1, query: action.query };
  // 형식 오류는 요청하지 않는다. 진행 중이던 요청의 응답도 이 번호에서 버려진다
  if (action.type === "reject") return { request: state.request + 1, query: null, result: { state: "invalid" } };
  // 상세를 닫으면 조건과 결과를 모두 비운다. 번호를 새로 붙여 진행 중이던 조회의 늦은 응답도 버린다 (#1081)
  if (action.type === "close") return { request: state.request + 1, query: null };
  // 덧붙인 조회(관련 신고)가 401·403이면 찾은 회원을 비우고 로그인·권한 안내로 바꾼다 (#748-R3).
  // request는 이력 표를 연 회원 조회의 번호다. 그사이 새 검색을 시작했으면 이전 회원의 거절은 버린다(PR #962 리뷰).
  // 받아들이면 번호를 새로 붙여 진행 중이던 조회의 응답도 버린다. 다시 검색하면 새로 조회한다
  if (action.type === "deny") {
    return action.request === state.request
      ? { request: state.request + 1, query: state.query, result: { state: action.state } } : state;
  }
  // 회원 목록(#748-R5)이 401·403이면 어느 조회 중이든 결과를 비우고 안내로 바꾼다. 진행 중이던 조회의 응답도 버린다
  if (action.type === "block") return { request: state.request + 1, query: state.query, result: { state: action.state } };
  return action.request === state.request ? { ...state, result: action.result } : state;
}

// 지금 조회 결과가 로그인·권한 안내인지. 회원 조회·관련 신고·회원 목록 중 어느 요청이 401·403을 받았든
// 이 결과로 바뀌므로, 화면은 이때 이미 불러온 회원 목록도 함께 내린다 (#748-R5, PR #1008 리뷰)
export function memberAccessDenied(load: Pick<MemberLookupLoad<unknown, unknown>, "result">): boolean {
  return load.result?.state === "unauthorized" || load.result?.state === "forbidden";
}
