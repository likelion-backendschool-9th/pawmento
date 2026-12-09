import test from "node:test";
import assert from "node:assert/strict";
import { startAreaRegionRequest, type AreaRegionOutcome } from "../features/map/utils/areaRegionRequest.ts";
import { regionAnchor } from "../features/map/utils/regionAnchors.ts";
import { layoutRegionLabels } from "../features/map/utils/regionLabels.ts";
import {
  clusterTargetZoom,
  MAP_MIN_ZOOM,
  MAP_START_ZOOM,
  markerShiftToVisible,
  regionPlaceCenterShift,
  regionPlaceSheetInset,
  fitMargin,
  searchFitMargin,
  staticSearchView,
  STATIC_SPAN,
  placeMapOptions,
  retainAreaPins,
  shouldRecenterOnGrow,
  visibleCenterOffset,
} from "../features/map/utils/placeCanvas.ts";

// 휴대폰에서 장소 카드가 지도 아래를 덮는다. 선택한 마커가 그 뒤나 칩 뒤에 가려지지 않게 옮길 거리를 구한다(#172-S17).
const base = { height: 700, covered: 340 };

test("#493-S1 지역 집계 실패는 기존 핀으로 전환하고 취소된 결과는 전달하지 않는다", async () => {
  const bounds = { minLatitude: 37, maxLatitude: 38, minLongitude: 126, maxLongitude: 127 };
  const pins = { places: [], truncated: false, dataAsOf: null, sample: false };
  const fallback = await new Promise<AreaRegionOutcome>((resolve) => {
    startAreaRegionRequest({
      listRegions: async () => { throw new Error("집계 자료가 없어요."); },
      list: async () => pins,
    }, bounds, ["HOSPITAL"], "DISTRICT", resolve);
  });
  assert.deepEqual(fallback, { mode: "pins", result: pins });

  let complete: () => void = () => assert.fail("집계 조회가 시작되지 않았어요.");
  let aborted = false;
  const cancel = startAreaRegionRequest({
    listRegions: (_, __, ___, signal) => new Promise((resolve) => {
      signal?.addEventListener("abort", () => { aborted = true; });
      complete = () => resolve({ boundaryVersion: "v1", regions: [], unclassified: {} });
    }),
    list: async () => assert.fail("취소된 요청으로 핀을 조회하면 안 돼요."),
  }, bounds, ["HOSPITAL"], "DISTRICT", () => assert.fail("취소된 결과를 전달하면 안 돼요."));
  cancel();
  complete();
  await new Promise<void>((resolve) => setImmediate(resolve));
  assert.equal(aborted, true);
});

test("#493-S1 밀집한 지도에서 이름표 겹침을 줄이고 공간이 생기면 고정 좌표로 복원한다", () => {
  const center = { x: 100, y: 100 };
  const at = (code: string, x: number) => ({ x, y: 100, region: { code, name: "성수동1가" } });
  const markers = [at("A", 100), at("B", 151), at("C", 110)];
  assert.deepEqual(layoutRegionLabels(markers, center).map(({ region }) => region.code), ["A"]);
  assert.equal(layoutRegionLabels(markers, center, "C")[0]?.region.code, "C");
  assert.deepEqual(layoutRegionLabels(markers, center, undefined, true).map(({ region }) => region.code), ["A"]);
  assert.equal(layoutRegionLabels([at("A", 100), at("B", 230), at("C", -25)], center).length, 3);

  for (const code of ["28", "41", "28275", "41570"]) {
    const initial = { code, latitude: 37.5, longitude: 126.8 };
    const moved = { code, latitude: 37.7, longitude: 126.6 };
    assert.deepEqual(regionAnchor(initial), regionAnchor(moved));
    assert.notDeepEqual(regionAnchor(initial), { latitude: initial.latitude, longitude: initial.longitude });
  }
});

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

test("#317-S2 정보 지도는 시·도 화면에서 시작하고 한도보다 더 축소되지 않는다", () => {
  const options = placeMapOptions();
  assert.equal(options.minZoom, MAP_MIN_ZOOM);
  assert.equal(MAP_MIN_ZOOM, 11);
  // 첫 진입 배율이 축소 한도와 같다.
  assert.equal(options.zoom, MAP_START_ZOOM);
  assert.equal(options.zoom, options.minZoom);
  assert.equal(placeMapOptions(true).minZoom, 10);
});

test("#460-S1 같은 종류에서는 새 범위 안의 핀만 남기고 종류가 바뀌면 비운다", () => {
  const bounds = { minLatitude: 37, maxLatitude: 38, minLongitude: 126, maxLongitude: 127 };
  const inside = { latitude: 37.5, longitude: 126.5 };
  const edge = { latitude: 38, longitude: 127 };
  const outside = { latitude: 37.5, longitude: 127.5 };
  const previous = [inside, outside, edge];

  assert.deepEqual(retainAreaPins(previous, bounds, true), [inside, edge]);
  assert.deepEqual(retainAreaPins([outside], bounds, true), []);
  assert.deepEqual(retainAreaPins(previous, bounds, false), []);
  assert.deepEqual(retainAreaPins(previous, null, true), []);
});

test("#317-S4 시트가 아래를 덮으면 내 위치 점이 위 여백 아래부터 시트 위까지의 영역에 놓이고, 덮지 않으면 지도의 한가운데다", () => {
  for (const height of [354, 486, 638, 762]) {
    // 덮지 않으면 위·아래 여백이 같아 점이 한가운데다
    assert.equal(visibleCenterOffset(height, 0), 0);
    for (const covered of [150, 205, 420, 600]) {
      const margin = fitMargin(height, covered);
      const dotY = (margin.top + (height - margin.bottom)) / 2;
      // 점이 들어갈 영역이 남아 있으면(시트가 지도를 거의 다 덮지 않으면) 점은 위 여백 아래, 시트 윗면 위에 있다
      if (height - covered > margin.top + 40) {
        assert.ok(dotY >= margin.top, `높이 ${height}, 덮음 ${covered}: 점이 위 여백 안에 있다`);
        assert.ok(dotY <= height - covered, `높이 ${height}, 덮음 ${covered}: 점이 시트에 가려진다`);
      }
    }
  }
  // 시트가 커질 때는 내 위치 점이 지도 영역 안에 있을 때만 다시 맞추고, 지도를 다른 동네로 옮겨 두었으면 그대로 둔다
  const area = { minLatitude: 37.49, minLongitude: 127.02, maxLatitude: 37.51, maxLongitude: 127.04 };
  const inside = { latitude: 37.5, longitude: 127.03 };
  assert.equal(shouldRecenterOnGrow(true, inside, area), true);
  // 영역 밖(지도를 옮겨 둠), 가장자리 바로 밖
  assert.equal(shouldRecenterOnGrow(true, { latitude: 37.6, longitude: 127.03 }, area), false);
  assert.equal(shouldRecenterOnGrow(true, { latitude: 37.5, longitude: 127.0401 }, area), false);
  // 가장자리 위는 영역 안이다
  assert.equal(shouldRecenterOnGrow(true, { latitude: 37.49, longitude: 127.02 }, area), true);
  // 작아졌거나 점·영역을 모르면 맞추지 않는다
  assert.equal(shouldRecenterOnGrow(false, inside, area), false);
  assert.equal(shouldRecenterOnGrow(true, null, area), false);
  assert.equal(shouldRecenterOnGrow(true, inside, null), false);
});

test("#195-S11 검색 결과를 확대할 때 카드 위에 반경이 들어오고 낮은 화면에도 지도 공간이 남는다", () => {
  const point = { latitude: 37.5, longitude: 127 };
  for (const [width, height, covered] of [[390, 700, 250], [844, 274, 90]]) {
    const { top, bottom } = searchFitMargin(height, covered);
    const { scale, center } = staticSearchView(point, 200, width, height, covered);
    const span = STATIC_SPAN.latitude * scale;
    const pinY = height * (0.5 + (center.latitude - point.latitude) / span);
    assert.equal(bottom, covered);
    assert.ok(height - top - bottom >= 64);
    assert.ok((pinY - top) / height * span >= 0.0017986);
    assert.ok((height - bottom - pinY) / height * span >= 0.0017986);
  }
  const short = searchFitMargin(274, 250);
  assert.ok(short.top + short.bottom <= 210);
  const generic = fitMargin(274, 250);
  assert.ok(generic.top + generic.bottom < 274);
});

test("#493-S1 keeps a district representative visible with the smallest center shift", () => {
  assert.deepEqual(regionPlaceCenterShift({ x: 240, y: 180 }, 320, 600, 0), { x: 0, y: 0 });
  assert.deepEqual(regionPlaceCenterShift({ x: 356, y: 180 }, 320, 600, 0), { x: 56, y: 0 });
  assert.deepEqual(regionPlaceCenterShift({ x: 12, y: 420 }, 320, 600, 220), { x: -8, y: 40 });

  const place = { x: 160, y: 520 };
  const currentInset = regionPlaceSheetInset(600, 0, "hidden");
  const restoredInset = regionPlaceSheetInset(600, 0, "small");
  const hiddenShift = regionPlaceCenterShift(place, 320, 600, currentInset);
  const restoredShift = regionPlaceCenterShift(place, 320, 600, restoredInset);
  assert.ok(place.y - hiddenShift.y + 17 > 435);
  assert.ok(place.y - restoredShift.y + 17 <= 435);
  assert.ok(place.y - restoredShift.y + 17 <= 600 - (restoredInset - 18));
});

test("#368-S2 숫자 원을 누르면 한 번에 묶음이 풀리는 배율로 확대하고, 최대 배율에서도 그대로면 목록을 연다 (고침 #1007)", () => {
  // 시트·검색창을 뺀 보이는 영역
  const viewport = { width: 400, height: 400 };
  // 20px 떨어진 두 곳: 한 단계면 핀(34px)이 겹치지 않는다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 20, y: 0 }], 15, 21, viewport), 16);
  // 3px 떨어진 두 곳: 한 단계씩이 아니라 네 단계(48px)를 한 번에 확대한다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 3, y: 0 }], 15, 21, viewport), 19);
  // 같은 좌표 세 곳(44px 묶음)과 따로 떨어진 한 곳: 둘이 갈라지는 배율까지만 확대한다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 0, y: 0 }, { x: 0, y: 0 }, { x: 0, y: 10 }], 15, 21, viewport), 17);
  // 묶음 전체가 보이는 영역에 들어오는 배율을 넘지 않는다(세로 90px → 400px 영역에서는 한 단계)
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 2, y: 0 }, { x: 0, y: 90 }], 15, 21, viewport), 16);
  // 최대 배율에서 일부만 갈라지면 최대 배율까지 확대한다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 3, y: 0 }, { x: 60, y: 0 }], 18, 20, viewport), 20);
  // 같은 좌표 두 곳씩이 9px 간격이면 최대 배율(36px)에서도 44px 묶음끼리 겹쳐 한 묶음이라 확대하지 않는다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 0, y: 0 }, { x: 9, y: 0 }, { x: 9, y: 0 }], 18, 20, viewport), null);
  // 절반 시트로 보이는 높이가 80px이면 세로 25px 간격 세 곳은 한 단계만 확대해도 영역을 벗어나므로 확대하지 않는다
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 0, y: 25 }, { x: 0, y: 50 }], 15, 21, { width: 360, height: 80 }), null);
  // 모두 같은 좌표이거나, 이미 최대 배율이면 확대하지 않는다
  assert.equal(clusterTargetZoom([{ x: 5, y: 5 }, { x: 5, y: 5 }, { x: 5, y: 5 }], 15, 21, viewport), null);
  assert.equal(clusterTargetZoom([{ x: 0, y: 0 }, { x: 20, y: 0 }], 21, 21, viewport), null);
});
