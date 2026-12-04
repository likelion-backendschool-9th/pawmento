import test from "node:test";
import assert from "node:assert/strict";
import { areaSheetView, nearbySheetResult, sheetCount } from "../features/map/utils/nearbyView.ts";
import { myLocationReference } from "../features/map/utils/nearby.ts";
import { EARTH_RADIUS_METERS, toDegrees } from "../features/map/utils/geo.ts";
import type { Place, PlaceCategory } from "../features/map/types/Place.ts";

// 시나리오는 docs/map/map-sheet.md(#317)에 있다. "이 지역 장소" 시트에 보일 내용을 정하는 규칙을 확인한다.

const ME = { latitude: 37.5445, longitude: 127.0374 };
const REFERENCE = myLocationReference(ME);

const place = (id: string, name: string, latitude: number, longitude: number): Place => ({
  id,
  category: "HOSPITAL",
  name,
  address: null,
  phone: null,
  latitude,
  longitude,
  open24h: false,
  open24hBasis: null,
  openingHours: null,
  closedDays: null,
});
const northOf = (meters: number) => ME.latitude + toDegrees(meters / EARTH_RADIUS_METERS);
const view = (places: Place[], extra: Partial<Parameters<typeof areaSheetView>[0]> = {}) =>
  areaSheetView({ places, loading: false, error: "", truncated: false, nothingChosen: false, ...extra });

test("#226-S5 거리의 기준을 알면 지도 영역의 장소에 거리가 붙고 가까운 순이다. 기준이 없으면 서버가 준 순서 그대로 거리가 없다", () => {
  const places = [
    place("far", "먼 병원", northOf(2400), ME.longitude),
    place("near", "가까운 병원", northOf(140), ME.longitude),
    place("mid", "중간 병원", northOf(990), ME.longitude),
  ];
  const withReference = view(places, { reference: REFERENCE });
  // 제목은 늘 "이 지역 장소"이고, 예전 반경(500m·1km·3km) 밖의 장소도 지도 영역 안이면 보인다
  assert.equal(withReference.title, "이 지역 장소");
  assert.equal(withReference.summary, "3곳");
  assert.equal(withReference.body.kind, "rows");
  if (withReference.body.kind !== "rows") return;
  assert.deepEqual(withReference.body.rows.map((row) => [row.place.id, row.distance]), [["near", "140m"], ["mid", "990m"], ["far", "2.4km"]]);

  const without = view(places);
  assert.equal(without.title, "이 지역 장소");
  assert.equal(without.body.kind === "rows" && without.body.rows.map((row) => [row.place.id, row.distance]).join("|"), "far,|near,|mid,");
});

test("#317-S8 재조회 중 같은 종류의 장소 목록을 유지하고, 로딩·오류·빈 결과를 구분한다", () => {
  const categories: PlaceCategory[] = ["HOSPITAL"];
  const prior = { places: [place("old", "이전 병원", ME.latitude, ME.longitude)], truncated: false, dataAsOf: null, sample: false };
  const input = { result: null, previous: { categories, result: prior }, categories, level: null, previousLevel: null, loading: true };
  const retained = nearbySheetResult(input);
  assert.equal(retained, prior);
  assert.equal(view(retained?.places ?? [], { loading: true }).body.kind, "rows");
  assert.equal(nearbySheetResult({ ...input, categories: ["GROOMING"] }), null);
  assert.equal(nearbySheetResult({ ...input, level: "DISTRICT" }), null);
  assert.equal(nearbySheetResult({ ...input, previousLevel: "PROVINCE" }), null);
  assert.equal(nearbySheetResult({ ...input, loading: false }), null);
  const fresh = { ...prior, places: [] };
  assert.equal(nearbySheetResult({ ...input, result: fresh, loading: false }), fresh);

  const loading = view([], { loading: true });
  assert.equal(loading.body.kind, "loading");
  assert.equal(loading.summary, "찾는 중이에요");
  assert.equal(sheetCount(loading), null);
  const failed = view([], { error: "서버 오류" });
  assert.deepEqual(failed.body, { kind: "error", message: "서버 오류" });
  assert.equal(failed.summary, "불러오지 못했어요");
  assert.equal(view([place("1", "병원", northOf(100), ME.longitude)], { nothingChosen: true }).body.kind, "nothingChosen");
  const empty = view([]);
  assert.equal(empty.body.kind, "none");
  assert.equal(sheetCount(empty), 0);
});

test("#317-S8 서버가 조회를 잘랐으면 개수에 이상이 붙고 목록 아래에 안내가 붙는다. 비어 있어도 그 안내를 잃지 않는다", () => {
  const places = [place("1", "병원", northOf(100), ME.longitude)];
  const more = view(places, { truncated: true, reference: REFERENCE });
  assert.equal(more.summary, "1곳 이상");
  assert.equal(more.countMore, true);
  assert.equal(more.body.kind === "rows" && more.body.note, "장소가 많아서 일부만 보여요. 지도를 확대해 보세요");
  // 잘리지 않았으면 그대로다
  assert.equal(view(places).summary, "1곳");
  assert.equal(view(places).countMore, false);
  // 비어 있어도 서버가 잘랐다면 "없다"고 단정하지 않는다
  const none = view([], { truncated: true });
  assert.equal(none.body.kind === "none" && none.body.note, "조회된 장소가 많아 일부만 확인했어요");
});
