import type { MapBounds } from "../types/MapBounds.ts";
import type { PlaceCategory, PlaceList, PlaceRegionList, PlaceRepository, RegionLevel } from "../types/Place.ts";

export type AreaRegionOutcome =
  | { mode: "regions"; result: PlaceRegionList }
  | { mode: "pins"; result: PlaceList }
  | { mode: "error"; message: string };

export function startAreaRegionRequest(
  repository: Pick<PlaceRepository, "listRegions" | "list">,
  bounds: MapBounds,
  categories: readonly PlaceCategory[],
  level: RegionLevel,
  accept: (outcome: AreaRegionOutcome) => void,
): () => void {
  const controller = new AbortController();
  const { signal } = controller;
  const deliver = (outcome: AreaRegionOutcome) => {
    if (!signal.aborted) accept(outcome);
  };
  void (async () => {
    if (repository.listRegions) {
      try {
        const result = await repository.listRegions(bounds, categories, level, signal);
        deliver({ mode: "regions", result });
        return;
      } catch {
        if (signal.aborted) return;
      }
    }
    try {
      deliver({ mode: "pins", result: await repository.list(bounds, { categories }) });
    } catch (cause) {
      deliver({ mode: "error", message: cause instanceof Error ? cause.message : "장소를 불러오지 못했어요." });
    }
  })();
  return () => controller.abort();
}
