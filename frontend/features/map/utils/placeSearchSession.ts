import type { Place, PlaceCategory, PlaceHit, SearchArea } from "../types/Place.ts";
import type { SheetView } from "./nearbyView.ts";
import type { PlaceSearchState } from "./placeSearchController.ts";
import { distanceLabel } from "./placeDistance.ts";
import { withPinned } from "./placeSearchSelection.ts";

const NO_PLACES: PlaceHit[] = [];
const NO_AREAS: SearchArea[] = [];

export function confirmedSearchAreas(state: PlaceSearchState, query: string): SearchArea[] {
  if (state.status !== "done" || state.text.trim() !== query) return NO_AREAS;
  return state.result?.areas ?? NO_AREAS;
}

export function confirmedSearchPlaces(state: PlaceSearchState, query: string | null): PlaceHit[] {
  if (!query || state.status !== "done" || state.text.trim() !== query) return NO_PLACES;
  return state.result?.places ?? NO_PLACES;
}

export function searchCanvasPlaces(confirmed: boolean, results: PlaceHit[], area: Place[], pinned: Place | null, categories: PlaceCategory[]): Place[] {
  if (confirmed) return withPinned(results, pinned);
  return withPinned(area, pinned).filter((place) => place.id === pinned?.id || categories.includes(place.category));
}

export function confirmedSearchSheet(state: PlaceSearchState, query: string): SheetView {
  const title = "검색 결과";
  const places = confirmedSearchPlaces(state, query);
  if (state.text.trim() !== query || state.status === "loading" || state.status === "idle") {
    return { title, summary: "찾는 중이에요", body: { kind: "loading" } };
  }
  if (state.status === "error") {
    return { title, summary: "검색하지 못했어요", body: { kind: "error", message: state.message } };
  }
  const truncated = state.result?.truncated;
  const note = truncated ? "더 있어요. 더 자세히 입력해 보세요" : null;
  const areaCount = confirmedSearchAreas(state, query).length;
  const placeCount = places.length + "곳" + (truncated ? " 이상" : "");
  const summary = areaCount ? `지역·역 ${areaCount}개 · 장소 ${placeCount}` : placeCount;
  if (!places.length) return { title, summary, body: { kind: "none", text: "‘" + query + "’에 맞는 장소가 없어요. 이름이나 주소의 일부로 다시 검색해 보세요.", note } };
  return { title, summary, body: { kind: "rows", note, rows: places.map((place) => ({
    place, distance: place.distanceMeters === null ? "" : distanceLabel(place.distanceMeters),
  })) } };
}

export function searchFocusTarget(source: "row" | "pin" | "input", visible: boolean) {
  return source !== "input" && visible ? source : "handle";
}
