import test from "node:test";
import assert from "node:assert/strict";
import {
  PLACE_CATEGORIES,
  type Place,
  type PlaceCategory,
  type PlaceList,
} from "../features/map/types/Place.ts";
import {
  countByCategory,
  toggleCategory,
} from "../features/map/utils/placeCounts.ts";
import { startAreaPlaceRequest, type AreaPlaceOutcome } from "../features/map/utils/areaPlaceRequest.ts";
import { areaSheetView } from "../features/map/utils/nearbyView.ts";
import { PLACE_STYLE, placeMarkup } from "../features/map/utils/placeMarkup.ts";
import {
  MOBILE_NAV_LIMIT,
  mobileNavLinks,
} from "../features/shell/utils/mobileNavigation.ts";
import { DEMO_PLACES } from "../mocks/fixtures/demoPlaces.ts";

const place = (id: string, category: PlaceCategory): Place => ({
  ...DEMO_PLACES[0],
  id,
  category,
});

test("#172-S16 종류 칩의 숫자는 영역 안 장소를 종류별로 센 값이고, 없는 종류는 0이다", () => {
  const counts = countByCategory([
    place("1", "HOSPITAL"),
    place("2", "HOSPITAL"),
    place("3", "GROOMING"),
  ]);

  assert.deepEqual(counts, { HOSPITAL: 2, GROOMING: 1, SHELTER: 0 });
  assert.deepEqual(countByCategory([]), {
    HOSPITAL: 0,
    GROOMING: 0,
    SHELTER: 0,
  });
});

test("#172-S16 칩을 누르면 그 종류가 켜지고 꺼지며, 켜진 종류의 순서는 항상 같다", () => {
  let selected: PlaceCategory[] = [...PLACE_CATEGORIES];

  selected = toggleCategory(selected, "GROOMING");
  assert.deepEqual(selected, ["HOSPITAL", "SHELTER"]);

  // 다시 켜면 원래 자리로 돌아간다(누른 순서가 아니라 정해진 순서)
  selected = toggleCategory(selected, "GROOMING");
  assert.deepEqual(selected, ["HOSPITAL", "GROOMING", "SHELTER"]);

  // 모두 끌 수 있고, 하나만 켤 수도 있다
  assert.deepEqual(toggleCategory(["SHELTER"], "SHELTER"), []);
  assert.deepEqual(toggleCategory([], "SHELTER"), ["SHELTER"]);
  // 입력을 바꾸지 않는다
  const original: PlaceCategory[] = ["HOSPITAL"];
  toggleCategory(original, "GROOMING");
  assert.deepEqual(original, ["HOSPITAL"]);
});

test("#172-S16 종류마다 마커의 색과 모양이 다르고 선택하면 후광이 생긴다", () => {
  const markups = PLACE_CATEGORIES.map((category) => placeMarkup(category));
  assert.equal(
    new Set(markups).size,
    PLACE_CATEGORIES.length,
    "종류마다 다르다",
  );
  const colors = PLACE_CATEGORIES.map(
    (category) => PLACE_STYLE[category].color,
  );
  assert.equal(
    new Set(colors).size,
    PLACE_CATEGORIES.length,
    "색이 겹치지 않는다",
  );
  for (const category of PLACE_CATEGORIES) {
    assert.ok(placeMarkup(category).includes(PLACE_STYLE[category].color));
    assert.ok(placeMarkup(category).includes('aria-hidden="true"'));
    assert.ok(
      placeMarkup(category, true).length > placeMarkup(category).length,
      "선택하면 후광이 더해진다",
    );
  }
  assert.deepEqual(
    PLACE_CATEGORIES.map((category) => PLACE_STYLE[category].label),
    ["병원", "미용", "보호센터"],
  );
});

test("#172-S16 (고침 #233: 마이페이지 마지막 고정) 하단은 네 항목과 마이페이지 다섯 칸이며 더보기는 없다", () => {
  const links = [
    { label: "홈" },
    { label: "다이어리" },
    { label: "지도" },
    { label: "커뮤니티" },
  ];
  const profile = { label: "마이페이지" };

  const nav = mobileNavLinks(links, profile);

  assert.deepEqual(
    nav.map((link) => link.label),
    ["홈", "다이어리", "지도", "커뮤니티", "마이페이지"],
  );
  assert.equal(nav.length, MOBILE_NAV_LIMIT + 1);

  // 후보가 다섯 개여도 하단은 다섯 칸이며 전달한 마지막 항목을 보존한다. 모드 선택은 #233-S2에서 검사한다.
  const candidates = [
    ...links.slice(0, 3),
    { label: "우체통" },
    { label: "커뮤니티" },
  ];
  const crowdedNav = mobileNavLinks(candidates, profile);
  assert.equal(crowdedNav.length, 5);
  assert.equal(crowdedNav[crowdedNav.length - 1].label, "마이페이지");
  assert.ok(!crowdedNav.some((link) => link.label === "더보기"));
});

test("#172-S16 마커 크기는 선택 여부와 별개로 인자로 정할 수 있다", () => {
  assert.match(placeMarkup("HOSPITAL"), /width="34" height="34"/);
  assert.match(placeMarkup("HOSPITAL", true), /width="52" height="52"/);
  // 카드 안의 작은 아이콘처럼 지도 밖에서는 크기를 직접 정한다
  assert.match(placeMarkup("SHELTER", false, 20), /width="20" height="20"/);
});

test("#412-S1 선택한 종류로 다시 조회하고 늦은 전체 응답은 버린다", async () => {
  const bounds = { minLatitude: 37.54, maxLatitude: 37.55, minLongitude: 127.03, maxLongitude: 127.04 };
  const pending = () => {
    let resolve!: (result: PlaceList) => void;
    const promise = new Promise<PlaceList>((complete) => { resolve = complete; });
    return { promise, resolve };
  };
  const full = pending();
  const filtered = pending();
  const requests = [full, filtered];
  const queries: unknown[] = [];
  const repository = {
    list(area: typeof bounds, query?: { categories?: readonly PlaceCategory[] }) {
      queries.push({ area, categories: query?.categories });
      return requests[queries.length - 1].promise;
    },
  };
  const accepted: AreaPlaceOutcome[] = [];
  const record = (outcome: AreaPlaceOutcome) => { accepted.push(outcome); };
  const cancel = startAreaPlaceRequest(repository, bounds, PLACE_CATEGORIES, record);
  cancel();
  startAreaPlaceRequest(repository, bounds, ["SHELTER"], record);
  assert.deepEqual(queries, [
    { area: bounds, categories: PLACE_CATEGORIES },
    { area: bounds, categories: ["SHELTER"] },
  ]);
  assert.deepEqual(accepted, []);

  const shelter = { places: [place("1", "SHELTER")], truncated: false, dataAsOf: null, sample: false };
  filtered.resolve(shelter);
  await filtered.promise;
  full.resolve({ places: [place("2", "HOSPITAL")], truncated: true, dataAsOf: null, sample: false });
  await full.promise;

  assert.deepEqual(accepted, [{ result: shelter }]);
  assert.equal(areaSheetView({ ...shelter, loading: false, error: "", nothingChosen: false }).summary, "1곳");
});
