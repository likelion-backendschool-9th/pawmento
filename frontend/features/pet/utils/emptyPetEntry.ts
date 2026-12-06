import type { ServerPetState } from "../types/ServerPet.ts";
import type { AccessRecheckState } from "./serverPetSelection.ts";

/** 0마리 회원의 앱 진입 판단(#626-S2·S3). open: 그대로 연다, checking: 확인 전이라 내용을 열지 않는다,
 * failed: 목록을 확인하지 못해 다시 시도를 보인다, welcome: 첫 선택(/welcome)으로 replace한다.
 * 화면 진입 UX일 뿐이며 서버 권한 검사를 대신하지 않는다 */
export type EmptyPetEntry = "open" | "checking" | "failed" | "welcome";

// 0마리여도 열 수 있는 곳: 새 아이 등록, 초대 코드 참여, 관리자 화면. 로그아웃은 첫 선택 화면의 계정 줄에서 한다
export function isEmptyPetAllowedRoute(pathname: string) {
  return isFirstSetupRoute(pathname) || pathname === "/admin" || pathname.startsWith("/admin/");
}

// 첫 선택에서 이어지는 최초 설정 단계
function isFirstSetupRoute(pathname: string) {
  return pathname === "/pets/new" || pathname === "/family/join";
}

const petManagementDetailRoute = /^\/pets\/manage\/([^/]+)\/?$/;

export function hasNoPet(state: ServerPetState, recheck: AccessRecheckState) {
  return state.status === "empty" ||
    ((state.status === "forbidden" || state.status === "missing") && recheck.status === "done" && recheck.remaining === 0);
}

/** entryPending: 이번 화면 진입(주소 변경)의 확인이 아직 끝나지 않았다. 이전 화면에서 확인한 아이가 남아 있어도
 * 그 사이 다른 기기에서 접근을 잃었을 수 있으므로, 대상 없는 일반 화면은 확인이 끝날 때까지 열지 않는다(#694 리뷰) */
/** removalHeldPetId: 제거를 마치고 남은 목록을 확인하기 전인 관리 상세의 아이(petRemovalHold) */
export function emptyPetEntry(pathname: string, explicitPetId: string | undefined, state: ServerPetState, recheck: AccessRecheckState, entryPending = false, removalHeldPetId: string | null = null): EmptyPetEntry {
  if (isEmptyPetAllowedRoute(pathname)) return "open";
  // 그 관리 상세는 탭 복귀 재조회 결과(확인 중·실패·0마리)와 관계없이 연 채 둔다. 이동은 화면이 목록을 확인해 정한다(#708-S7, #814 재리뷰).
  // 세션을 잃었으면 기존 판단대로 로그인 복구에 맡긴다
  if (removalHeldPetId !== null && state.status !== "session-lost" &&
    petManagementDetailRoute.exec(pathname)?.[1] === removalHeldPetId) return "open";
  if (hasNoPet(state, recheck)) return "welcome";
  // 주소로 아이를 연 화면은 그 아이의 확인 결과를 기존 상태 화면이 보여 준다
  if (explicitPetId !== undefined) return "open";
  if (entryPending) return "checking";
  // 관리 상세에서 보고 있던 아이를 제거해 접근을 잃어도 그 화면을 연 채 둔다. 화면이 남은 목록을 확인해 다음 길을 정한다(#708-S7)
  if (petManagementDetailRoute.test(pathname) && (state.status === "forbidden" || state.status === "missing")) return "open";
  if (state.status === "ready" || state.status === "unselected") return "open";
  // 진입 확인을 마친 뒤 포커스 재확인 등으로 아이 하나를 다시 확인하는 중이거나 그 확인만 실패했으면 연 화면을 유지한다
  if ((state.status === "loading" || state.status === "error") && state.requestedId !== null) return "open";
  if (state.status === "error") return "failed";
  return "checking";
}

/** 0마리 회원의 최초 설정에서는 일반 메뉴(더보기·하단 메뉴)를 보이지 않는다(#626 최초 설정 경계, #694 리뷰).
 * 확인 중인 화면도 아직 함께하는 아이를 모르므로 숨긴다 */
export function hidesAppMenu(pathname: string, entry: EmptyPetEntry, state: ServerPetState, recheck: AccessRecheckState) {
  if (entry !== "open") return true;
  if (!isFirstSetupRoute(pathname)) return false;
  if (hasNoPet(state, recheck)) return true;
  // 여러 마리라 고르지 않았거나, 확인한(또는 확인 중인) 아이가 있으면 함께하는 아이가 있는 회원이다
  return state.status !== "unselected" && state.requestedId === null;
}
