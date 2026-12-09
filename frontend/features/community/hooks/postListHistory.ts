import type { PostListPosition } from "../utils/postList";

const historyKey = "communityListPosition";

export function savePostListPosition(session: string, category: string, position: PostListPosition) {
  // 상세로 이동하기 전에 지금 목록의 방문 기록에만 복원 정보를 남긴다.
  window.history.replaceState({
    ...window.history.state,
    [historyKey]: { ...position, session, category, documentOrigin: performance.timeOrigin },
  }, "");
}

export function readPostListPosition(session: string, category: string): PostListPosition | undefined {
  const saved: unknown = window.history.state?.[historyKey];
  if (!saved || typeof saved !== "object" ||
    !("session" in saved) || saved.session !== session ||
    !("category" in saved) || saved.category !== category ||
    !("documentOrigin" in saved) || saved.documentOrigin !== performance.timeOrigin ||
    !("ids" in saved) || !Array.isArray(saved.ids) ||
    !saved.ids.every((id): id is string => typeof id === "string") ||
    !("anchorId" in saved) || typeof saved.anchorId !== "string" ||
    !("offset" in saved) || typeof saved.offset !== "number" || !Number.isFinite(saved.offset) ||
    !("pageCount" in saved) || typeof saved.pageCount !== "number" ||
    !Number.isSafeInteger(saved.pageCount) || saved.pageCount < 1) return;
  return { ids: saved.ids, anchorId: saved.anchorId, offset: saved.offset, pageCount: saved.pageCount };
}

export function clearPostListPosition() {
  const state = window.history.state;
  if (state?.[historyKey]) {
    window.history.replaceState({ ...state, [historyKey]: null }, "");
  }
}
