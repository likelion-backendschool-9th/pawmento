export function isAdminPath(pathname: string) {
  return pathname === "/admin" || pathname.startsWith("/admin/");
}

// 서버 연결을 마친 화면만 연다. pet별 기록 경로는 공통 서버 아이 조회 제공 전까지 준비 상태다.
export function isHttpEntryRoute(pathname: string) {
  if (["/pets", "/pets/new", "/family/join", "/places", "/more", "/account", "/settings", "/policies", "/notices", "/inquiry", "/me", "/me/activity"].includes(pathname)) return true;
  return /^\/pets\/manage\/[^/]+(?:\/family)?\/?$/.test(pathname) ||
    /^\/family\/invite\/[^/]+\/?$/.test(pathname) ||
    pathname === "/community" || pathname.startsWith("/community/");
}
