import type { MapPoint } from "../types/MapBounds.ts";
import { distanceBetween } from "./walk.ts";

// 내 위치 점 앞 빛줄기가 가리킬 방향(#1007-S7). 북쪽 0°, 시계 방향으로 0~360이다.

// 이보다 작게 흔들리면 빛줄기를 다시 그리지 않는다
export const HEADING_STEP_DEGREES = 3;
// 두 점이 이만큼 떨어져야 진행 방향으로 쓴다. 서 있을 때 GPS가 흔들려 방향이 도는 것을 막는다
export const TRAVEL_MIN_METERS = 3;

export function normalizeHeading(degrees: number): number {
  const value = ((degrees % 360) + 360) % 360;
  return value === 360 ? 0 : value;
}

export type OrientationReading = {
  webkitCompassHeading?: number | null;
  alpha?: number | null;
  absolute?: boolean;
};

// 방향 센서 값. iOS는 webkitCompassHeading(나침반 방향), 그 밖은 절대 방향 이벤트의 alpha(반시계)를 쓴다.
// 화면을 가로로 돌리면 기기 위쪽과 화면 위쪽이 달라지므로 화면 각도만큼 보정한다.
export function sensorHeading(reading: OrientationReading, screenAngle = 0): number | null {
  const compass = reading.webkitCompassHeading;
  if (typeof compass === "number" && Number.isFinite(compass)) return normalizeHeading(compass + screenAngle);
  const alpha = reading.alpha;
  if (reading.absolute && typeof alpha === "number" && Number.isFinite(alpha)) return normalizeHeading(360 - alpha + screenAngle);
  return null;
}

// 진행 방향. 마지막 점과, 그보다 앞서 3m 넘게 떨어진 가장 가까운 점을 잇는다.
// 서 있는 동안 받은 점은 가까워서 건너뛰므로 마지막 방향이 그대로 남는다(#1007-S6). 그런 점이 없으면 없음이다.
// 일시정지·위치 끊김 뒤의 점(breakBefore)을 넘어가지 않는다. 멈춘 동안 옮긴 방향을 걷는 방향으로 보이지 않기 위해서다
export function travelHeading(points: readonly (MapPoint & { breakBefore?: boolean })[]): number | null {
  const to = points[points.length - 1];
  if (!to) return null;
  let from: MapPoint | undefined;
  for (let i = points.length - 2; i >= Math.max(0, points.length - 30); i -= 1) {
    if (points[i + 1].breakBefore) break;
    if (distanceBetween(points[i], to) >= TRAVEL_MIN_METERS) { from = points[i]; break; }
  }
  if (!from) return null;
  const rad = Math.PI / 180;
  const φ1 = from.latitude * rad;
  const φ2 = to.latitude * rad;
  const Δλ = (to.longitude - from.longitude) * rad;
  const y = Math.sin(Δλ) * Math.cos(φ2);
  const x = Math.cos(φ1) * Math.sin(φ2) - Math.sin(φ1) * Math.cos(φ2) * Math.cos(Δλ);
  return normalizeHeading(Math.atan2(y, x) / rad);
}

// 센서 값이 있으면 그것을, 없으면 진행 방향을, 둘 다 없으면 없음을 고른다.
export function pickHeading(sensor: number | null, travel: number | null): number | null {
  return sensor ?? travel ?? null;
}

// 지금 보이는 방향에서 새 방향으로 다시 그릴지. 359°와 1°처럼 0°를 넘는 차이도 짧은 쪽으로 잰다.
export function headingChanged(shown: number | null, next: number | null): boolean {
  if (shown === null || next === null) return shown !== next;
  const diff = Math.abs(normalizeHeading(next - shown + 180) - 180);
  return diff >= HEADING_STEP_DEGREES;
}
