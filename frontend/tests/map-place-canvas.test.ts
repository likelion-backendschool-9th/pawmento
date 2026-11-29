import test from "node:test";
import assert from "node:assert/strict";
import {
  MAP_MIN_ZOOM,
  MAP_START_ZOOM,
  markerShiftToVisible,
  placeMapOptions,
  zoomToFitRadius,
} from "../features/map/utils/placeCanvas.ts";

// 휴대폰에서 장소 카드가 지도 아래를 덮는다. 선택한 마커가 그 뒤나 칩 뒤에 가려지지 않게 옮길 거리를 구한다(#172-S17).
const base = { height: 700, covered: 340 };

test("#172-S17 카드가 지도를 덮지 않으면(PC) 지도를 옮기지 않는다", () => {
  assert.equal(markerShiftToVisible({ y: 650, height: 700, covered: 0 }), 0);
});

test("#172-S17 마커가 카드 위의 보이는 영역 안에 있으면 지도를 옮기지 않는다", () => {
  // 보이는 영역은 칩(64) 아래부터 카드 위쪽에서 여백(36)을 뺀 324까지다
  assert.equal(markerShiftToVisible({ ...base, y: 64 }), 0);
  assert.equal(markerShiftToVisible({ ...base, y: 200 }), 0);
  assert.equal(markerShiftToVisible({ ...base, y: 324 }), 0);
});

test("#172-S17 마커가 카드 뒤에 있으면 보이는 영역의 가운데로 올린다(양수 = 위로)", () => {
  // 가운데는 64 + (324 - 64) / 2 = 194
  assert.equal(markerShiftToVisible({ ...base, y: 500 }), 500 - 194);
  assert.equal(markerShiftToVisible({ ...base, y: 325 }), 325 - 194);
});

test("#172-S17 마커가 위쪽 칩에 가려지면 아래로 내린다(음수)", () => {
  assert.equal(markerShiftToVisible({ ...base, y: 20 }), 20 - 194);
});

test("#172-S17 카드가 너무 커서 보이는 영역이 없으면 옮기지 않는다(어디로 옮겨도 가려진다)", () => {
  assert.equal(markerShiftToVisible({ y: 300, height: 400, covered: 340 }), 0);
});

test("#317-S2 정보 지도는 한 도시 정도까지만 줄어든다: 만들 때 최소 확대 단계를 한곳의 상수로 넘긴다", () => {
  const options = placeMapOptions();
  assert.equal(options.minZoom, MAP_MIN_ZOOM);
  // 처음 열 때의 확대 단계는 한도보다 가깝다(동네가 보인다)
  assert.equal(options.zoom, MAP_START_ZOOM);
  assert.ok(options.zoom > options.minZoom);
  // 한도는 한 도시 정도(휴대폰 가로 약 12km)라서 전국·광역이 보이지 않는다. 9~10단계 이하는 광역이다
  assert.ok(MAP_MIN_ZOOM >= 11 && MAP_MIN_ZOOM <= 13);
});

test("#317-S2 반경 3km를 가장 좁은 휴대폰(가로 320px)에서도 한도 안에서 볼 수 있다", () => {
  // 서울 위도에서 3km 반경(지름 6km)이 보이게 맞춘 확대 단계는 한도보다 같거나 가깝다(한도가 3km를 막지 않는다)
  for (const width of [320, 360, 390, 430]) {
    const zoom = zoomToFitRadius(3000, width, 37.5445);
    assert.ok(zoom >= MAP_MIN_ZOOM, `${width}px: ${zoom} < ${MAP_MIN_ZOOM}`);
  }
  // 500m·1km는 더 가까이 맞춘다
  assert.ok(zoomToFitRadius(500, 390, 37.5445) > zoomToFitRadius(3000, 390, 37.5445));
});
