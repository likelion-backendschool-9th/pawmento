import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminMemberReportPage, MemberReportRelation } from "../types/adminMember.ts";

export const memberReportRelationLabels: Record<MemberReportRelation, string> = {
  REPORTER: "신고자", TARGET_AUTHOR: "신고 대상 작성자",
};

export type MemberReportHistoryFailure = "error" | "unauthorized" | "forbidden";

export function reportHistoryFailure(cause: unknown): MemberReportHistoryFailure {
  const code = cause instanceof ApplicationError ? cause.code : "";
  return code === "UNAUTHORIZED" ? "unauthorized" : code === "FORBIDDEN" ? "forbidden" : "error";
}

// 한 회원의 관련 신고 이력 (#748-R3). cursors는 방문한 페이지의 커서를 순서대로 두고 마지막이 지금 페이지다(첫 페이지는 null).
// 커서는 주소에 두지 않고 이 화면 메모리에만 둔다. 이동·다시 시도마다 번호를 새로 붙이고 이전 결과를 지우며,
// 이전 번호의 늦은 응답은 버린다. 다른 회원을 찾으면 화면이 이 상태를 새로 만들어 첫 페이지부터 읽는다.
// 전체 회원 목록(#748-R5)도 같은 커서 이동을 쓰므로 페이지 모양을 P로 받는다
export type MemberReportHistory<P = AdminMemberReportPage> = {
  cursors: (string | null)[];
  request: number;
  result?: { state: "ready"; page: P } | { state: MemberReportHistoryFailure };
};
export type MemberReportHistoryAction<P = AdminMemberReportPage> =
  | { type: "next"; cursor: string }
  | { type: "previous" }
  | { type: "retry" }
  | { type: "settle"; request: number; result: NonNullable<MemberReportHistory<P>["result"]> };

export const initialReportHistory: MemberReportHistory = { cursors: [null], request: 0 };

export const currentReportCursor = <P>(state: MemberReportHistory<P>) => state.cursors[state.cursors.length - 1];

export function memberReportHistory<P = AdminMemberReportPage>(
  state: MemberReportHistory<P>, action: MemberReportHistoryAction<P>,
): MemberReportHistory<P> {
  switch (action.type) {
    case "next": return { cursors: [...state.cursors, action.cursor], request: state.request + 1 };
    case "previous":
      return state.cursors.length > 1 ? { cursors: state.cursors.slice(0, -1), request: state.request + 1 } : state;
    // 실패한 커서로 한 번 더 읽는다
    case "retry": return { cursors: state.cursors, request: state.request + 1 };
    case "settle": return action.request === state.request ? { ...state, result: action.result } : state;
  }
}
