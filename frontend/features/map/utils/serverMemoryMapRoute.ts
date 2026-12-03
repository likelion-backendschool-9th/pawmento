/** 산책 주소는 별도 연결 전까지 HTTP 화면에서 열지 않는다. */
export function serverMemoryMapRoute(pathname: string) {
  const match = /^\/pets\/([1-9]\d*)\/map$/.exec(pathname);
  return match ? { petId: match[1] } : null;
}
