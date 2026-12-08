import test from "node:test";
import assert from "node:assert/strict";
import {
  MyLocationController,
  type LocationFix,
  type LocationReadResult,
  type LocationSource,
} from "../features/map/utils/myLocationController.ts";
import { memoryMapFix } from "../features/map/utils/memoryMapLocation.ts";
import { MEMORY_LOCATION_INTRO } from "../features/map/utils/myLocationText.ts";
import { boundsAround, NEARBY_FIT_METERS } from "../features/map/utils/nearby.ts";
import { createMapPinApi } from "../features/map/api/mapPinApi.ts";
import type { MapBounds } from "../features/map/types/MapBounds.ts";
import type { PlaceQuery } from "../features/map/types/Place.ts";

const FIX: LocationFix = { point: { latitude: 37.5446, longitude: 127.0374 }, accuracy: 30 };
const flush = () => new Promise((resolve) => setImmediate(resolve));

function places() {
  const calls: { bounds: MapBounds; query?: PlaceQuery }[] = [];
  return {
    calls,
    list: async (bounds: MapBounds, query?: PlaceQuery) => {
      calls.push({ bounds, query });
      return { places: [], truncated: false, dataAsOf: null, sample: false };
    },
  };
}

function screen(result: LocationReadResult) {
  const repository = places();
  const shown: LocationFix[] = [];
  const source: LocationSource = { supported: true, permission: async () => "granted", read: async () => result };
  const controller = new MyLocationController(source, { get: () => true, set: () => {} },
    (fix) => memoryMapFix(repository, fix, (value) => shown.push(value)));
  return { controller, repository, shown };
}

test("#967-S13 추억 지도에서 내 위치를 읽으면 핀 조회와 따로 그 반경 영역에 nearMe=true를 한 번 보내고 지도를 옮긴다", async () => {
  const { controller, repository, shown } = screen({ ok: true, fix: FIX });
  await controller.press();
  await flush();
  assert.deepEqual(repository.calls, [{ bounds: boundsAround(FIX.point, NEARBY_FIT_METERS), query: { nearMe: true } }]);
  assert.deepEqual(shown, [FIX]);
  assert.ok(MEMORY_LOCATION_INTRO.note.includes("위치정보 이용 확인자료"), "처음 안내에 이용 기록을 알린다(#967-S12)");
});

test("#967-S13 위치 읽기가 거부·시간 초과로 실패하면 nearMe=true 요청을 보내지 않는다", async () => {
  for (const reason of ["denied", "timeout", "unavailable"] as const) {
    const { controller, repository, shown } = screen({ ok: false, reason });
    await controller.press();
    await flush();
    assert.equal(repository.calls.length, 0, reason);
    assert.equal(shown.length, 0, reason);
  }
});

test("#967-S13 손으로 옮긴 범위의 핀 조회에는 nearMe 표시가 없다", async () => {
  const seen: string[] = [];
  const api = createMapPinApi({
    get: async <T,>(path: string) => {
      seen.push(path);
      return { pins: [], truncated: false } as T;
    },
  } as never);
  await api.listPins("7", { minLatitude: 37.54, minLongitude: 127.03, maxLatitude: 37.55, maxLongitude: 127.04 });
  assert.equal(seen.length, 1);
  assert.doesNotMatch(seen[0], /nearMe/);
});
