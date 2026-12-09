import type { MapBounds, MapPoint } from "@/features/map/types/MapBounds";
import type { Place, PlaceRegion, RegionLevel, SearchArea } from "@/features/map/types/Place";
import { EARTH_RADIUS_METERS, toDegrees } from "./geo.ts";
import { sheetDragHeights } from "./sheetDrag.ts";
import type { SheetSize } from "./sheetState.ts";
import { containsPoint } from "./mapBounds.ts";
import { clusterPins } from "./placeCluster.ts";

// 지도를 이 지점으로 옮겨 달라는 요청(검색 결과를 눌렀을 때, #195-S11). token이 바뀔 때마다 한 번씩 옮긴다(같은 지점을 다시 눌러도 옮긴다).
// fitRadiusMeters가 있으면 그 반경이 보이게 확대 수준도 맞춘다(내 위치로 옮길 때, #226-S2). 없으면 확대 수준은 그대로다.
// recenter가 true이면 확대 수준은 그대로 두고, 점이 검색창·칩 아래부터 시트·카드 위까지의 보이는 영역 가운데에 오도록 지도를 옮긴다(시트가 커졌을 때, #317-S4·S5).
export type PlaceFocus = { point: MapPoint; token: number; fitRadiusMeters?: number; resultBounds?: MapBounds; recenter?: boolean; regionZoom?: number; placeZoom?: number };

// 지도에 점과 정확도 원으로 보이는 내 위치(#226-S2). accuracy는 미터다.
export type MyLocationMark = { point: MapPoint; accuracy: number };

// 정보 지도의 그림을 그리는 쪽(네이버 지도, 정적 지도)이 화면과 주고받는 약속이다.
export type PlaceClusterSelection = { places: readonly Place[]; note: string | null };

export type PlaceCanvasProps = {
  center: MapPoint;
  places: Place[];
  regions?: readonly PlaceRegion[];
  provinceLabels?: boolean;
  onRegionSelect?: (region: PlaceRegion) => void;
  selectedRegionCode?: string;
  areaNote: string | null;
  // 일반 지도는 영역 응답을 기다린 뒤 확대 초점을 복원한다. 검색 지도는 영역 조회와 무관하다.
  areaLoading?: boolean;
  selectedId: string | null;
  onSelect: (placeId: string | null) => void;
  onClusterOpen: (selection: PlaceClusterSelection) => void;
  onBoundsChange: (bounds: MapBounds, zoom?: number) => void;
  // 카드가 지도 아래를 덮은 높이(px). 덮고 있지 않으면 0이다. 선택한 마커가 카드 뒤에 가려지지 않게 지도를 옮길 때 쓴다.
  coveredBottom?: () => number;
  placeSheetSize?: SheetSize;
  // 지도를 옮겨 달라는 요청. 지도의 중심은 처음에만 center를 쓰고, 그 뒤의 이동은 이 요청으로만 한다
  focus?: PlaceFocus | null;
  // 내 위치. 있으면 점과 정확도 원을 그린다
  me?: MyLocationMark | null;
  searchArea?: SearchArea | null;
};

export type ClusterZoomFocus = { ids: string[]; sawLoading: boolean };

// 확대 직후에는 아직 이전 영역을 그리는 중일 수 있다. 새 영역의 조회가 시작하고 끝난 뒤에만 초점을 옮긴다.
export function clusterZoomReady(target: ClusterZoomFocus, areaLoading: boolean | undefined): boolean {
  if (areaLoading === undefined) return true;
  if (areaLoading) target.sawLoading = true;
  return !areaLoading && target.sawLoading;
}

// 첫 화면 배율까지 축소할 수 있다.
export const MAP_MIN_ZOOM = 11;
export const SEARCH_RESULTS_MIN_ZOOM = 10;
export const PLACE_OVERVIEW_CENTER: MapPoint = { latitude: 37.49, longitude: 126.90 };
export const MAP_START_ZOOM = 11;

export function placeRegionLevel(zoom: number): RegionLevel | null {
  return zoom < 12 ? "PROVINCE" : zoom < 13 ? "DISTRICT" : null;
}

// 목표 줌의 시트 여백을 현재 투영의 픽셀로 환산한다.
export function regionCenterOffset(currentZoom: number, targetZoom: number, height: number, coveredBottom: number) {
  return visibleCenterOffset(height, coveredBottom) / 2 ** (targetZoom - currentZoom);
}

// The district layer hides the sheet during the click. Reserve its restored height
// and the pin radius so the whole pin can be tapped after the zoom.
export function regionPlaceSheetInset(height: number, covered: number, size: SheetSize) {
  const restored = sheetDragHeights(height, Infinity)[size];
  return Math.max(covered, restored ? restored + 18 : 0);
}

export function regionPlaceCenterShift(
  place: { x: number; y: number },
  width: number,
  height: number,
  covered: number,
) {
  const inset = fitMargin(height, covered);
  const horizontalInset = Math.min(inset.left, Math.max(0, (width - 1) / 2));
  const x = Math.min(Math.max(place.x, horizontalInset), width - horizontalInset);
  const y = Math.min(Math.max(place.y, inset.top), height - inset.bottom);
  return { x: place.x - x, y: place.y - y };
}

// #460-S1: 요청이 바뀌는 동안에도 같은 종류의 화면 안 핀은 유지한다.
export function retainAreaPins<T extends MapPoint>(
  previous: readonly T[],
  bounds: MapBounds | null,
  sameCategories: boolean,
): T[] {
  if (!bounds || !sameCategories) return [];
  return previous.filter((point) => containsPoint(bounds, point));
}

// 정보 지도를 만들 때 넘기는 옵션(중심은 화면이 따로 넘긴다). 한도를 한곳에서 정해 두고 테스트로 지킨다.
export function placeMapOptions(searchResults = false) {
  return {
    zoom: MAP_START_ZOOM,
    minZoom: searchResults ? SEARCH_RESULTS_MIN_ZOOM : MAP_MIN_ZOOM,
    zoomControl: false,
    tileDuration: 120,
    scaleControl: false,
    mapDataControl: false,
  };
}

// 예시 지도(정적)가 보여 주는 기본 영역의 크기(도). 사용자가 움직일 수 없고 정해진 영역만 보여 준다.
export const STATIC_SPAN = { latitude: 0.0075, longitude: 0.014 };

// 예시 지도에서 요청한 반경(미터)의 원이 보이도록 맞추는 배율. 작은 반경은 1보다 작아져 검색 결과도 확대된다(#195-S11).
// 위쪽 검색창·종류 칩이 덮는 자리와 여백을 감안해 원의 지름보다 35% 넓게 보인다(#226-S2)
export function staticSpanScale(radiusMeters: number): number {
  const diameterDegrees = 2 * toDegrees(radiusMeters / EARTH_RADIUS_METERS);
  return (diameterDegrees * 1.35) / STATIC_SPAN.latitude;
}

// 내 위치로 옮길 때 네이버 지도의 fitBounds에 넘기는 여백(px). 위·아래를 같게 해서 내 위치 점이 지도의 한가운데에 놓이게 한다.
// 목록 시트(NearbySheet)가 점이 한가운데에 있다는 것을 전제로 높이를 정하기 때문이다(예시 지도도 점이 한가운데다).
// 위쪽의 검색창·종류 칩이 덮는 만큼은 위·아래 모두 비워 두고(최대 120px), 지도가 낮으면 그만큼 줄인다.
// 아래를 시트나 카드가 덮고 있으면(covered px) 그 높이만큼 아래를 더 비워, 점이 위쪽(검색창·칩) 아래부터 시트 위까지의 가운데에 놓이게 한다(#317-S4).
// 덮은 높이가 위 여백보다 작으면 위·아래를 같게 두어 점이 지도의 한가운데에 놓인다.
export function fitMargin(
  stageHeight: number,
  covered = 0,
): { top: number; right: number; bottom: number; left: number } {
  const symmetricLimit = Math.max(0, (stageHeight - 1) / 2);
  const top = Math.min(symmetricLimit, Math.max(20, Math.min(120, (stageHeight - 200) / 2)));
  return { top, right: 20, bottom: Math.min(Math.max(top, covered), Math.max(0, stageHeight - top - 1)), left: 20 };
}

// 검색창과 종류 칩 아래에 지도 공간을 남기고, 카드 윗면까지를 확대에 쓴다.
export function searchFitMargin(height: number, covered: number) {
  const top = Math.min(120, Math.max(0, height - 64));
  const bottom = Math.min(Math.max(covered, 0), Math.max(0, height - top - 64));
  return { top, bottom, left: 20, right: 20 };
}

export function staticSearchView(point: MapPoint, radius: number, width: number, height: number, covered: number) {
  const { top, bottom, left, right } = searchFitMargin(height, covered);
  const diameter = 2 * toDegrees(radius / EARTH_RADIUS_METERS);
  const latitudeScale = diameter / STATIC_SPAN.latitude * height / Math.max(1, height - top - bottom);
  const longitudeScale = diameter / Math.cos(point.latitude * Math.PI / 180) / STATIC_SPAN.longitude
    * width / Math.max(1, width - left - right);
  const scale = Math.max(latitudeScale, longitudeScale);
  return {
    scale,
    center: {
      latitude: point.latitude + (top - bottom) / (2 * height) * STATIC_SPAN.latitude * scale,
      longitude: point.longitude,
    },
  };
}

// 점을 보이는 영역의 가운데에 두려고 지도의 가운데에서 위로(음수) 옮길 픽셀. 지도의 중심을 점의 위치에서 그만큼 남쪽으로 두면 된다.
export function visibleCenterOffset(stageHeight: number, covered: number): number {
  const margin = fitMargin(stageHeight, covered);
  return (margin.top - margin.bottom) / 2;
}

// 카드가 지도 아래쪽을 덮을 때 선택한 마커(위에서 y픽셀)가 보이는 영역 안에 오도록 마커를 위로 옮길 픽셀을 구한다.
// 위로 옮기면 양수, 아래로 옮기면 음수이고, 이미 보이면 0이다. 위쪽 topInset은 종류 칩이 차지하는 자리다.
export function markerShiftToVisible({
  y,
  height,
  covered,
  topInset = 64,
  margin = 36,
}: {
  y: number;
  height: number;
  covered: number;
  topInset?: number;
  margin?: number;
}): number {
  if (covered <= 0) return 0;
  const visibleBottom = height - covered - margin;
  if (visibleBottom <= topInset) return 0;
  if (y >= topInset && y <= visibleBottom) return 0;
  // 보이는 영역의 가운데쯤에 둔다
  const target = topInset + (visibleBottom - topInset) / 2;
  return y - target;
}

// 시트가 커졌을 때 내 위치 점이 가려지지 않게 지도를 다시 맞출지(#317-S4). 점이 지금 지도 영역 안에 있을 때만 맞춘다.
// 사용자가 지도를 다른 동네로 옮겨 두었으면(점이 영역 밖) 그대로 둔다. 목록이 지도 영역을 따라 바뀌므로, 되돌리면 보려던 목록이 사라진다.
export function shouldRecenterOnGrow(grew: boolean, point: MapPoint | null, bounds: MapBounds | null): boolean {
  return grew && point !== null && bounds !== null && containsPoint(bounds, point);
}

// 묶음을 누르면 한 번에 풀리는 배율로 확대한다(#368-S2, 고침 #1007). points는 지금 배율의 화면 좌표(px)다.
// 지도와 같은 묶음 계산(clusterPins)으로 배율마다 묶음이 실제로 나뉘는지 본다. 좌표가 다른 장소끼리 모두 갈라지는 첫 배율과,
// 묶음 전체가 보이는 영역(viewport: 시트·검색창을 뺀 높이)에 들어오는 배율 중 낮은 쪽이다.
// 모두 같은 좌표이거나, 최대 배율에서도 한 묶음으로 남거나, 한 단계도 보이는 영역에 맞지 않으면 null이다(확대하지 않고 목록을 연다).
export function clusterTargetZoom(
  points: readonly { x: number; y: number }[],
  zoom: number,
  maxZoom: number,
  viewport: { width: number; height: number },
): number | null {
  const room = Math.floor(maxZoom - zoom);
  if (room <= 0) return null;
  const spots = points.map(({ x, y }) => `${x},${y}`);
  const groupsAt = (step: number) => {
    const scale = 2 ** step;
    return clusterPins(points.map(({ x, y }, index) => ({ id: String(index), x: x * scale, y: y * scale, size: 34 })));
  };
  if (groupsAt(room).length < 2) return null;
  let resolved = room;
  for (let step = 1; step < room; step++) {
    const settled = groupsAt(step).every(({ ids }) => ids.every((id) => spots[Number(id)] === spots[Number(ids[0])]));
    if (settled) { resolved = step; break; }
  }
  const xs = points.map(({ x }) => x);
  const ys = points.map(({ y }) => y);
  const spanX = Math.max(...xs) - Math.min(...xs);
  const spanY = Math.max(...ys) - Math.min(...ys);
  // 핀이 보이는 영역의 가장자리에 걸리지 않게 양쪽에 40px씩 남긴다.
  const fitX = spanX ? Math.log2(Math.max(viewport.width - 80, 1) / spanX) : Infinity;
  const fitY = spanY ? Math.log2(Math.max(viewport.height - 80, 1) / spanY) : Infinity;
  const fit = Math.floor(Math.min(fitX, fitY));
  // 한 단계만 확대해도 보이는 영역을 벗어나면 핀이 검색창이나 시트 뒤로 밀리므로 확대하지 않고 목록을 연다
  if (fit < 1) return null;
  return zoom + Math.min(resolved, fit);
}
