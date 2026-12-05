/** HTTP 추억 지도의 기억핀 주소를 고른다. */
export function serverMemoryMapRoute(pathname: string) {
  const match = /^\/pets\/([1-9]\d*)\/map$/.exec(pathname);
  return match ? { petId: match[1] } : null;
}
