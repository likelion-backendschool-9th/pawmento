import type { AdminMemberListRowPage } from "../types/adminMember.ts";
import {
  memberReportHistory, type MemberReportHistory, type MemberReportHistoryAction,
} from "./memberReportHistoryState.ts";

// 전체 회원 목록의 커서 이동 (#748-R5). 관련 신고 이력과 같은 규칙이다: cursors의 마지막이 지금 페이지이고(첫 페이지는 null),
// 커서는 주소에 두지 않고 이 화면 메모리에만 둔다. 이동·다시 시도마다 번호를 새로 붙이고 이전 번호의 늦은 응답은 버린다.
// 다시 시도는 실패한 커서로 한 번 더 읽는다
export type MemberListLoad = MemberReportHistory<AdminMemberListRowPage>;
export type MemberListAction = MemberReportHistoryAction<AdminMemberListRowPage>;

export const initialMemberList: MemberListLoad = { cursors: [null], request: 0 };

export function memberListLoad(state: MemberListLoad, action: MemberListAction): MemberListLoad {
  return memberReportHistory(state, action);
}
