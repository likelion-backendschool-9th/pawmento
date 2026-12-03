// 네이버 지도(Dynamic Map) JavaScript SDK를 필요할 때 한 번만 불러온다.
// Client ID는 브라우저에 공개되는 값이다. Client Secret은 서버에서만 쓰고 여기에는 두지 않는다.
export type NaverLatLng = { lat(): number; lng(): number };
export type NaverBounds = { getSW(): NaverLatLng; getNE(): NaverLatLng };
export type NaverLatLngBounds = { extend(point: NaverLatLng): NaverLatLngBounds };
export type NaverPoint = { x: number; y: number };
export type NaverMap = {
  getProjection(): {
    fromCoordToOffset(point: NaverLatLng): NaverPoint;
    fromOffsetToCoord(point: unknown): NaverLatLng;
  };
  getZoom(): number;
  getMaxZoom(): number;
  getMinZoom(): number;
  setOptions(options: { minZoom: number }): void;
  setZoom(zoom: number, effect?: boolean): void;
  morph(center: NaverLatLng, zoom: number): void;
  fitBounds(
    bounds: NaverLatLngBounds,
    margin?: { top: number; right: number; bottom: number; left: number },
  ): void;
  getBounds(): NaverBounds;
  getCenter(): NaverLatLng;
  setCenter(center: NaverLatLng): void;
  setSize(size: unknown): void;
  destroy(): void;
};
export type NaverMarker = {
  setMap(map: NaverMap | null): void;
  setPosition(position: NaverLatLng): void;
};
export type NaverCircle = {
  setMap(map: NaverMap | null): void;
  setCenter(center: NaverLatLng): void;
  setRadius(radius: number): void;
};
export type NaverPolyline = {
  setMap(map: NaverMap | null): void;
  setPath(path: NaverLatLng[]): void;
};
export type NaverMapsApi = {
  Map: new (element: HTMLElement, options: Record<string, unknown>) => NaverMap;
  LatLng: new (latitude: number, longitude: number) => NaverLatLng;
  Size: new (width: number, height: number) => unknown;
  Point: new (x: number, y: number) => unknown;
  Marker: new (options: Record<string, unknown>) => NaverMarker;
  LatLngBounds: new (southWest: NaverLatLng, northEast: NaverLatLng) => NaverLatLngBounds;
  Polyline: new (options: Record<string, unknown>) => NaverPolyline;
  Circle: new (options: Record<string, unknown>) => NaverCircle;
  Event: {
    addListener(
      target: object,
      eventName: string,
      handler: () => void,
    ): unknown;
    removeListener(listener: unknown): void;
  };
};

declare global {
  interface Window {
    naver?: { maps?: NaverMapsApi };
    navermap_authFailure?: () => void;
  }
}

let loading: Promise<NaverMapsApi> | null = null;
let loadAttempt = 0;

export function loadNaverMaps(clientId: string): Promise<NaverMapsApi> {
  if (window.naver?.maps) return Promise.resolve(window.naver.maps);
  if (loading) return loading;
  const attempt = new Promise<NaverMapsApi>((resolve, reject) => {
    const script = document.createElement("script");
    let settled = false;
    const finish = (maps?: NaverMapsApi) => {
      if (settled) return;
      settled = true;
      clearTimeout(timeout);
      script.onload = null;
      script.onerror = null;
      if (maps) resolve(maps);
      else {
        script.remove();
        reject(new Error("지도를 불러오지 못했어요."));
      }
    };
    // 캔버스의 준비 제한(15초) 전에 SDK 요청 자체를 종료해 다음 시도에서 새 요청을 만든다.
    const timeout = setTimeout(() => finish(), 10000);
    // 제거한 script의 네트워크가 계속 대기해도 브라우저가 같은 URL 요청에 합치지 않게 한다.
    const attemptNumber = loadAttempt++;
    script.src = `https://oapi.map.naver.com/openapi/v3/maps.js?ncpKeyId=${encodeURIComponent(clientId)}${attemptNumber ? `&pawmentoRetry=${attemptNumber}` : ""}`;
    script.async = true;
    script.onload = () => finish(window.naver?.maps);
    script.onerror = () => finish();
    try { document.head.appendChild(script); }
    catch { finish(); }
  });
  const tracked = attempt.catch((cause) => {
    // 이전 시도의 늦은 종료가 새 시도의 로딩 상태를 지우지 않게 한다.
    if (loading === tracked) loading = null;
    throw cause;
  });
  loading = tracked;
  return tracked;
}


type AuthFailureTarget = Pick<Window, "navermap_authFailure">;
type AuthFailureGroup = { listeners: Set<() => void>; previous: (() => void) | undefined; handler: () => void };
const authFailureGroups = new WeakMap<AuthFailureTarget, AuthFailureGroup>();

// 지도가 여러 개여도 SDK의 단일 콜백을 공유한다. 마지막 구독을 해제하면 기존 콜백을 복구한다.
export function subscribeNaverAuthFailure(target: AuthFailureTarget, listener: () => void): () => void {
  let group = authFailureGroups.get(target);
  if (!group) {
    const listeners = new Set<() => void>();
    const previous = target.navermap_authFailure;
    const handler = () => { previous?.(); [...listeners].forEach((notify) => notify()); };
    group = { listeners, previous, handler };
    authFailureGroups.set(target, group);
    target.navermap_authFailure = handler;
  }
  const current = group;
  const subscription = () => listener();
  current.listeners.add(subscription);
  return () => {
    current.listeners.delete(subscription);
    if (current.listeners.size > 0 || authFailureGroups.get(target) !== current) return;
    if (target.navermap_authFailure === current.handler) {
      if (current.previous) target.navermap_authFailure = current.previous;
      else delete target.navermap_authFailure;
    }
    authFailureGroups.delete(target);
  };
}
