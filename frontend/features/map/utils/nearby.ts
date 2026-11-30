import type { MapBounds, MapPoint } from "../types/MapBounds.ts";
import type { Place } from "../types/Place.ts";
import { asRequestPoint, EARTH_RADIUS_METERS, haversineMeters, toDegrees, toRadians } from "./geo.ts";
import { clampBounds } from "./mapBounds.ts";

// 이 지역 장소 목록의 거리·정렬 규칙(#226, #317). 화면 없이 테스트한다. 서버는 바꾸지 않고 지도 영역 조회 결과에 화면에서 거리를 붙이고 정렬한다.

// "내 위치"를 누르면 지도를 그 위치로 옮기면서 반지름 이만큼의 원이 보이게 맞춘다(#317-S4). 목록을 거르는 반경이 아니다
export const NEARBY_FIT_METERS = 500;

// 검색 결과를 누르면 선택한 장소가 또렷이 보이도록 이 반경에 맞춘다(#195-S11).
export const SEARCH_RESULT_FIT_METERS = 200;

// 요청 좌표(소수점 여섯 자리, placeApi의 toFixed(6))로 바뀌어도 영역이 반경을 덮도록, 바깥쪽으로 여유를 두고 여섯 자리로 올림/내림한다.
// 여섯 자리 반올림은 한 변을 최대 0.0000005도(약 5cm) 안쪽으로 좁힐 수 있어서다(#226 리뷰).
const PAD_DEGREES = 2e-6;
const outward = (value: number, direction: "min" | "max") =>
  direction === "min" ? Math.floor((value - PAD_DEGREES) * 1e6) / 1e6 : Math.ceil((value + PAD_DEGREES) * 1e6) / 1e6;

// 기준점을 가운데로 하고 한 변이 반경의 두 배인 사각형 영역. 지도를 내 위치로 옮길 때 보일 영역을 구하는 데 쓴다.
// 서버가 받는 영역은 위도 ±90, 경도 ±180 안의 사각형 하나라서 날짜변경선(경도 180도)을 넘는 영역은 나타낼 수 없다.
// 이 앱의 지역(국내, 경도 약 124~132도)에서는 일어나지 않는다. 그 밖에서는 서버가 받는 범위로 자른다.
export function boundsAround(center: MapPoint, radiusMeters: number): MapBounds {
  const dLat = toDegrees(radiusMeters / EARTH_RADIUS_METERS);
  // 위도가 높을수록 같은 거리가 경도로는 더 넓다. 극점 근처에서 0으로 나누지 않게 한다
  const dLng = dLat / Math.max(Math.cos(toRadians(center.latitude)), 0.01);
  const area = clampBounds({
    minLatitude: outward(center.latitude - dLat, "min"),
    minLongitude: outward(center.longitude - dLng, "min"),
    maxLatitude: outward(center.latitude + dLat, "max"),
    maxLongitude: outward(center.longitude + dLng, "max"),
  });
  return area;
}

// meters는 정렬에 쓰는 실거리이고, distanceMeters는 화면에 보이는 정수 미터(반올림)다.
// 검색 API와 같은 기준이라, 같은 장소의 거리 글자가 검색과 목록에서 달라지지 않는다(#226-S5).
// 검색은 기준 좌표를 소수점 여섯 자리로 반올림해 서버에 보내고 서버가 그 좌표로 거리를 구한다. 그래서 표시 거리도 같은 좌표로 구한다.
export type NearbyPlace = { place: Place; meters: number; distanceMeters: number };

// 지도 영역의 장소를 기준점에서 가까운 순으로 만든다. 거리가 같으면 이름순이다(#226-S5, #317-S4).
// 반경으로 거르지 않는다(목록은 지도 영역 하나다). 좌표가 잘못된 장소는 뺀다.
export function placesByDistance(places: readonly Place[], origin: MapPoint): NearbyPlace[] {
  const sent = asRequestPoint(origin);
  return places
    .map((place) => {
      const meters = haversineMeters(origin, place);
      return { place, meters, distanceMeters: Math.round(haversineMeters(sent, place)) };
    })
    .filter((item) => Number.isFinite(item.meters))
    .sort((a, b) => a.meters - b.meters || a.place.name.localeCompare(b.place.name, "ko"));
}

// 거리의 기준은 가장 최근에 정한 지점이다(#226-S9). 내 위치를 누르면 "내 위치", 검색에서 지역·역을 고르면 그 이름이다. 목록은 지도 영역 하나이고 기준은 거리를 붙이는 데만 쓴다.
export type NearbyReference = { kind: "me" | "area"; point: MapPoint; name: string };

export const myLocationReference = (point: MapPoint): NearbyReference => ({
  kind: "me",
  point,
  name: "내 위치",
});

export const areaReference = (point: MapPoint, name: string): NearbyReference => ({
  kind: "area",
  point,
  name: name.trim() || "선택한 지점",
});

// 지도를 손으로 옮기기만 하면 거리의 기준은 바뀌지 않는다. 바꾸는 동작은 "내 위치"와 지역·역 선택뿐이라, 새 기준을 받았을 때만 바꾼다
export function nextReference(
  current: NearbyReference | null,
  next: NearbyReference | null,
): NearbyReference | null {
  return next ?? current;
}

// 목록 위 문구(#317-S3, S8). 제목은 늘 "이 지역 장소"이고, 거리의 기준이 있어도 같다. 서버가 조회를 잘랐으면 "N곳 이상"이다
export function countHeading(count: number, more = false): { title: string; summary: string } {
  return { title: "이 지역 장소", summary: more ? `${count}곳 이상` : `${count}곳` };
}
