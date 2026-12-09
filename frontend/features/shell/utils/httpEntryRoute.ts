export function isAdminPath(pathname: string) {
  return pathname === "/admin" || pathname.startsWith("/admin/");
}

// 서버 연결을 마친 화면만 연다. pet별 기록 경로는 공통 서버 아이 조회 제공 전까지 준비 상태다.
export function isHttpEntryRoute(pathname: string) {
  if (["/pets", "/pets/new", "/family/join", "/places", "/settings", "/account", "/account/password", "/policies", "/notices", "/inquiry", "/me", "/me/activity"].includes(pathname)) return true;
  return /^\/pets\/manage\/[^/]+(?:\/family)?\/?$/.test(pathname) ||
    /^\/family\/invite\/[^/]+\/?$/.test(pathname) ||
    // 남의 피드와 내 피드 주소. 내 주소는 FeedScreen이 /me로 보낸다 (#361-S6, #1004 리뷰)
    /^\/feed\/[^/]+\/?$/.test(pathname) ||
    pathname === "/community" || pathname.startsWith("/community/");
}
