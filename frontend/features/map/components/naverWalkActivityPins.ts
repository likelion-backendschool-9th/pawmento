import type { NaverMap, NaverMapsApi } from "../utils/naverMaps";
import { activityColors, activityIconPaths, activityLabels, activityPinOffsets, type WalkActivity } from "../utils/walkActivities";
import styles from "./WalkCanvas.module.css";

export function createNaverWalkActivityPins(maps: NaverMapsApi, instance: NaverMap, activities: readonly WalkActivity[]) {
    const offsets = activityPinOffsets(activities);
    return activities.map(({ kind, point }, index) => {
      const label = activityLabels[kind];
      const offset = offsets[index] * 30;
      const stemPath = kind === "photo" ? `M.5 .5 L${.5 - offset / 20} .5` : `M.5 .85 L${.5 - offset / 24} 1.2`;
      const stem = offset ? `<svg viewBox="0 0 1 1" style="position:absolute;inset:0;width:100%;height:100%;overflow:visible" aria-hidden="true"><path d="${stemPath}" fill="none" stroke="white" stroke-width=".1" /></svg>` : "";
      return new maps.Marker({
        map: instance,
        zIndex: 20,
        position: new maps.LatLng(point.latitude, point.longitude),
        icon: {
          content: `<span class="${styles.activityMarker}" role="img" aria-label="${label}" title="${label}" data-kind="${kind}" style="${kind === "photo" ? "" : `background:${activityColors[kind].surface};color:${activityColors[kind].ink}`}">${stem}<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${activityIconPaths[kind]}" /></svg></span>`,
          anchor: new maps.Point((kind === "photo" ? 12 : 14) - offset, kind === "photo" ? 12 : 31),
        },
      });
    });
}
