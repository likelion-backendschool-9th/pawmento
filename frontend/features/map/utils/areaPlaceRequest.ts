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
): () => void {
  let active = true;
  void (async () => {
    let outcome: AreaPlaceOutcome;
    try {
      outcome = { result: await repository.list(bounds, { categories }) };
    } catch (cause) {
      outcome = { error: cause instanceof Error ? cause.message : "장소를 불러오지 못했어요." };
    }
    if (active) accept(outcome);
  })();
  return () => { active = false; };
}

// 넓은 조회가 잘리면 네 구역을 한 번씩 조회한다. 취소 이후에는
// 분할 요청을 시작하거나 완료 결과를 화면에 전달하지 않는다.
export function startClusterAreaRequest(
  repository: Pick<PlaceRepository, "list">,
  bounds: MapBounds,
  categories: readonly PlaceCategory[],
  accept: (outcome: AreaPlaceOutcome) => void,
): () => void {
  let active = true;
  const cancel = startAreaPlaceRequest(repository, bounds, categories, (outcome) => {
    if (!outcome.result?.truncated) {
      accept(outcome);
      return;
    }
    const { minLatitude, maxLatitude, minLongitude, maxLongitude } = bounds;
    const middleLatitude = (minLatitude + maxLatitude) / 2;
    const middleLongitude = (minLongitude + maxLongitude) / 2;
    const quadrants = [
      { minLatitude, maxLatitude: middleLatitude, minLongitude, maxLongitude: middleLongitude },
      { minLatitude, maxLatitude: middleLatitude, minLongitude: middleLongitude, maxLongitude },
      { minLatitude: middleLatitude, maxLatitude, minLongitude, maxLongitude: middleLongitude },
      { minLatitude: middleLatitude, maxLatitude, minLongitude: middleLongitude, maxLongitude },
    ];
    void Promise.all(quadrants.map((quadrant) => repository.list(quadrant, { categories })))
      .then((parts) => {
        if (!active) return;
        if (parts.some(({ truncated }) => truncated)) {
          accept(outcome);
          return;
        }
        const places = [...new Map(parts.flatMap((part) => part.places.map((place) => [place.id, place] as const))).values()];
        accept({ result: { ...outcome.result, places, truncated: false } });
      })
      .catch(() => {
        if (active) accept(outcome);
      });
  });
  return () => {
    active = false;
    cancel();
  };
}
