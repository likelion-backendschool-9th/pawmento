import type { ServerPetState } from "../types/ServerPet.ts";
import type { AccessRecheckState } from "./serverPetSelection.ts";

/** 0마리 회원의 앱 진입 판단(#626-S2·S3). open: 그대로 연다, checking: 확인 전이라 내용을 열지 않는다,
 * failed: 목록을 확인하지 못해 다시 시도를 보인다, welcome: 첫 선택(/welcome)으로 replace한다.
 * 화면 진입 UX일 뿐이며 서버 권한 검사를 대신하지 않는다 */
export type EmptyPetEntry = "open" | "checking" | "failed" | "welcome";

// 0마리여도 열 수 있는 곳: 새 아이 등록, 초대 코드 참여, 로그아웃·탈퇴가 있는 내 정보, 관리자 화면
export function isEmptyPetAllowedRoute(pathname: string) {
  return pathname === "/pets/new" || pathname === "/family/join" || pathname === "/account" ||
    pathname === "/admin" || pathname.startsWith("/admin/");
}

export function emptyPetEntry(pathname: string, explicitPetId: string | undefined, state: ServerPetState, recheck: AccessRecheckState): EmptyPetEntry {
  if (isEmptyPetAllowedRoute(pathname)) return "open";
  if (state.status === "empty") return "welcome";
  if ((state.status === "forbidden" || state.status === "missing") && recheck.status === "done" && recheck.remaining === 0) return "welcome";
  // 주소로 아이를 연 화면은 그 아이의 확인 결과를 기존 상태 화면이 보여 준다
  if (explicitPetId !== undefined) return "open";
  if (state.status === "ready" || state.status === "unselected") return "open";
  // 아이 하나를 확인하는 중이거나 그 확인만 실패했으면 함께하는 아이가 있던 회원이다
  if ((state.status === "loading" || state.status === "error") && state.requestedId !== null) return "open";
  if (state.status === "error") return "failed";
  return "checking";
}
