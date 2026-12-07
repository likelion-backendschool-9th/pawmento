import type { MapPoint } from "../types/MapBounds";

export type WalkActivityKind = "stool" | "urine" | "photo";
export type WalkActivity = { id?: string; kind: WalkActivityKind; point: MapPoint; recordedAt?: string; photo?: string };
export const activityLabels = { stool: "배변", urine: "소변", photo: "사진" };
export const activityColors = {
  stool: { surface: "#fce9d1", ink: "#804a0b" },
  urine: { surface: "#d8e8fc", ink: "#074fe1" },
  photo: { surface: "#e8efcf", ink: "#31531f" },
};

export const activityIconPaths = {
  stool: "M6 20h12a4 4 0 0 0 1-7.9 3.6 3.6 0 0 0-3.7-3.7c.3-1.9-.8-3.5-2.4-4.3.2 1.8-1.3 2.5-2.7 3.1A4 4 0 0 0 7.5 11 4.5 4.5 0 0 0 6 20Z",
  urine: "M12 3c3.2 4.5 6.5 8.3 6.5 12a6.5 6.5 0 1 1-13 0c0-3.7 3.3-7.5 6.5-12Z",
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
