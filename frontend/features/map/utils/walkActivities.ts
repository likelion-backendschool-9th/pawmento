import type { MapPoint } from "../types/MapBounds";

// 산책 중 남기는 기록은 사진만 쓴다. 배변·소변은 없앴다(#979-R6)
export type WalkActivityKind = "photo";
export type WalkActivity = { id?: string; kind: WalkActivityKind; point: MapPoint; recordedAt?: string; photo?: string };
export const activityLabels = { photo: "사진" };

export const activityIconPaths = {
  photo: "M3 8h4l2-3h6l2 3h4a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1Z M15.5 13.5a3.5 3.5 0 1 0-7 0 3.5 3.5 0 1 0 7 0Z",
};

// Separate icons that share a GPS fix without changing the saved coordinates.
export function activityPinOffsets(activities: readonly WalkActivity[]) {
  const positions = new Map<string, number[]>();
  activities.forEach(({ point }, index) => {
    const key = `${point.latitude},${point.longitude}`;
    const group = positions.get(key) ?? [];
    group.push(index);
    positions.set(key, group);
  });
  const offsets = activities.map(() => 0);
  for (const group of positions.values()) {
    group.forEach((index, order) => { offsets[index] = order - (group.length - 1) / 2; });
  }
  return offsets;
}
