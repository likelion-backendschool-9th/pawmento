import type { Place, PlaceCategory, PlaceList, RegionLevel } from "../types/Place.ts";
import { countHeading, placesByDistance, type NearbyReference } from "./nearby.ts";
import { distanceLabel } from "./placeDistance.ts";

// "이 지역 장소" 시트에 무엇을 보일지 정하는 규칙(#317-S4, S8). 화면 없이 테스트한다.
// 목록은 지도에 지금 보이는 영역의 장소 하나다. 거리의 기준(내 위치 등)을 알면 줄마다 거리가 붙고 가까운 순으로 정렬된다.

export type NearbyRow = { place: Place; distance: string };

export type SheetBody =
  | { kind: "loading" }
  | { kind: "error"; message: string }
  | { kind: "nothingChosen"; text: string }
  | { kind: "rows"; rows: NearbyRow[]; note: string | null }
  // 이 지역에 장소가 없다
  | { kind: "none"; text: string; note: string | null };

// countMore: 서버가 조회를 잘라서 개수가 "이상"인 경우
export type SheetView = { title: string; summary: string; body: SheetBody; countMore?: boolean };

// #317-S8: 기존 목록은 같은 종류의 일반 장소 조회가 진행 중일 때만 유지한다.
export function nearbySheetResult({
  result, previous, categories, level, previousLevel, loading,
}: {
  result: PlaceList | null;
  previous: { categories: readonly PlaceCategory[]; result?: PlaceList } | null;
  categories: readonly PlaceCategory[];
  level: RegionLevel | null;
  previousLevel: RegionLevel | null | undefined;
  loading: boolean;
}): PlaceList | null {
  if (result) return result;
  if (!loading || level !== null || previousLevel !== null || previous?.categories !== categories) return null;
  return previous.result ?? null;
}

const NOTHING_CHOSEN = "보고 싶은 종류를 골라 주세요";

// 숨은 시트를 다시 여는 버튼에 붙일 개수(#317-S6). 불러오는 중이거나 오류면 모르므로 null이다
export function sheetCount(view: SheetView): number | null {
  const body = view.body;
  if (body.kind === "rows") return body.rows.length;
  if (body.kind === "none") return 0;
  return null;
}

export function areaSheetView(input: {
  places: readonly Place[];
  loading: boolean;
  error: string;
  truncated: boolean;
  nothingChosen: boolean;
  // 거리의 기준. 있으면 줄마다 거리를 붙이고 가까운 순으로 정렬한다
  reference?: NearbyReference | null;
}): SheetView {
  const heading = countHeading;
  if (input.nothingChosen) return { ...heading(0), body: { kind: "nothingChosen", text: NOTHING_CHOSEN } };
  if (input.error) return { title: heading(0).title, summary: "불러오지 못했어요", body: { kind: "error", message: input.error } };
  if (input.places.length === 0) {
    if (input.loading) return { title: heading(0).title, summary: "찾는 중이에요", body: { kind: "loading" } };
    return { ...heading(0), body: { kind: "none", text: "이 지역에는 장소가 없어요. 지도를 옮기거나 다른 종류를 켜 보세요", note: input.truncated ? "조회된 장소가 많아 일부만 확인했어요" : null } };
  }
  const rows: NearbyRow[] = input.reference
    ? placesByDistance(input.places, input.reference.point).map((item) => ({
        place: item.place,
        distance: distanceLabel(item.distanceMeters),
      }))
    : input.places.map((place) => ({ place, distance: "" }));
  return {
    ...heading(rows.length, input.truncated),
    countMore: input.truncated,
    body: {
      kind: "rows",
      rows,
      note: input.truncated ? "장소가 많아서 일부만 보여요. 지도를 확대해 보세요" : null,
    },
  };
}
