import type { MapBounds } from "../types/MapBounds.ts";
import type { PlaceCategory, PlaceList, PlaceRepository } from "../types/Place.ts";

export type AreaPlaceOutcome =
  | { result: PlaceList; error?: never }
  | { result?: never; error: string };

// 종류나 영역이 바뀌면 이전 요청을 취소한다. 서버 응답이 도착하더라도 화면에는 전달하지 않는다.
export function startAreaPlaceRequest(
  repository: Pick<PlaceRepository, "list">,
  bounds: MapBounds,
  categories: readonly PlaceCategory[],
  accept: (outcome: AreaPlaceOutcome) => void,
  nearMe = false,
): () => void {
  let active = true;
  void (async () => {
    let outcome: AreaPlaceOutcome;
    try {
      outcome = { result: await repository.list(bounds, { categories, nearMe }) };
    } catch (cause) {
      outcome = { error: cause instanceof Error ? cause.message : "장소를 불러오지 못했어요." };
    }
    if (active) accept(outcome);
  })();
  return () => { active = false; };
}
