import type { MapPoint } from "../types/MapBounds";

// 정보 지도 탐색 중심. 자동 생성되는 경계 대표점과 독립적으로 관리한다.
export const placeRegionAnchorOverrides = new Map<string, MapPoint>([
  ["11", { latitude: 37.535, longitude: 126.978 }],
  ["28", { latitude: 37.4563, longitude: 126.7052 }],
  ["41", { latitude: 37.2636, longitude: 127.0286 }],
]);
