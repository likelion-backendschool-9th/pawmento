import type { MapPoint } from "../types/MapBounds.ts";
import type { WalkPoint } from "../types/Walk.ts";
import { distanceBetween, isValidWalkPoint, SAMPLE_INTERVAL_MS } from "./walk.ts";

export const MAX_ACCURACY_METERS = 35;
const MAX_SAMPLE_AGE_MS = 15_000;
const BREAK_AFTER_MS = 45_000;
const MAX_SPEED_METERS_PER_SECOND = 8;

type Sample = MapPoint & { accuracy: number; timestamp: number };
type LocationStatus = "waiting" | "weak" | "ok" | "denied";

type Options = {
  geolocation?: Pick<Geolocation, "watchPosition" | "clearWatch">;
  previousPoint?: WalkPoint;
  breakOnResume?: boolean;
  now: () => number;
  interval: (tick: () => void) => () => void;
  onTick: (time: number) => void;
  onLocation: (state: LocationStatus) => void;
  onPoint: (point: WalkPoint) => void;
};

export function observeWalk({ geolocation, previousPoint, breakOnResume = false, now, interval, onTick, onLocation, onPoint }: Options) {
  let latest: Sample | null = null;
  let anchor: (MapPoint & { accuracy?: number }) | null = previousPoint ?? null;
  let trend: { last: MapPoint; length: number; steps: number } | null = null;
  let lastSampleAt: number | null = null;
  let lastFixAt = previousPoint ? Date.parse(previousPoint.recordedAt) : null;
  let pendingBreak = Boolean(previousPoint && breakOnResume);
  let stopped = false;
  let location: LocationStatus = "waiting";
  onLocation("waiting");
  const reportLocation = (state: LocationStatus) => {
    if (location === state) return;
    location = state;
    onLocation(state);
  };
  const startsNewSegment = (timestamp: number) =>
    pendingBreak || (lastFixAt !== null && timestamp - lastFixAt >= BREAK_AFTER_MS);
  const jitterThreshold = (sample: Sample) =>
    Math.max(5, Math.hypot(anchor?.accuracy ?? sample.accuracy, sample.accuracy) - 2);
  const watch = geolocation?.watchPosition(
    ({ coords: { latitude, longitude, accuracy }, timestamp }) => {
      if (stopped) return;
      if (!Number.isFinite(timestamp) || timestamp < 0 || timestamp > now()) return;
      if (!isValidWalkPoint({ latitude, longitude, recordedAt: new Date(timestamp).toISOString() }) ||
          !Number.isFinite(accuracy) || accuracy < 0 || accuracy > MAX_ACCURACY_METERS) {
        if (!latest && location !== "denied") reportLocation("weak");
        return;
      }
      if (latest && timestamp <= latest.timestamp) return;
      if (lastFixAt !== null && timestamp <= lastFixAt) return;
      const sample = { latitude, longitude, accuracy, timestamp };
      if (anchor && lastFixAt !== null && !startsNewSegment(timestamp)) {
        const distance = distanceBetween(anchor, sample);
        const elapsedSeconds = (timestamp - lastFixAt) / 1000;
        if (distance > jitterThreshold(sample) && distance / elapsedSeconds > MAX_SPEED_METERS_PER_SECOND) {
          if (!latest && location !== "denied") reportLocation("weak");
          return;
        }
      }
      latest = sample;
    },
    (error) => {
      if (stopped) return;
      if (error.code === error.PERMISSION_DENIED) {
        latest = null;
        if (lastFixAt !== null) pendingBreak = true;
        reportLocation("denied");
      } else if (!latest && location !== "denied") {
        reportLocation("weak");
      }
    },
    { enableHighAccuracy: true, maximumAge: 0 },
  );
  const stopTimer = interval(() => {
    if (stopped) return;
    const time = now();
    onTick(time);
    if (!latest) {
      if (lastFixAt !== null && time - lastFixAt > MAX_SAMPLE_AGE_MS && location === "ok") {
        reportLocation("weak");
      }
      return;
    }
    if (time - latest.timestamp > MAX_SAMPLE_AGE_MS) {
      latest = null;
      if (location !== "denied") reportLocation("weak");
      return;
    }
    if (lastSampleAt !== null && time - lastSampleAt < SAMPLE_INTERVAL_MS) return;
    const sample = latest;
    latest = null;
    if (lastFixAt !== null && sample.timestamp <= lastFixAt) return;
    const recordedAt = new Date(sample.timestamp).toISOString();
    const startsSegment = startsNewSegment(sample.timestamp);
    if (startsSegment || !anchor) {
      anchor = sample;
      trend = null;
    } else {
      const displacement = distanceBetween(anchor, sample);
      const step = distanceBetween(trend?.last ?? anchor, sample);
      const advance = displacement - distanceBetween(anchor, trend?.last ?? anchor);
      // A single uncertain fix is not enough. Repeated, mostly direct advances can establish motion within the error radius.
      trend = advance >= 3 && advance >= step * 0.8
        ? { last: sample, length: (trend?.length ?? 0) + step, steps: (trend?.steps ?? 0) + 1 }
        : null;
      const threshold = jitterThreshold(sample);
      const sustainedMotion = trend && displacement >= trend.length * 0.85 &&
        (trend.steps >= 4 || (trend.steps >= 2 && displacement >= threshold * 0.85));
      if (displacement > threshold || sustainedMotion) {
        anchor = sample;
        trend = null;
      }
    }
    pendingBreak = false;
    lastFixAt = sample.timestamp;
    lastSampleAt = time;
    reportLocation("ok");
    onPoint({ latitude: anchor.latitude, longitude: anchor.longitude, recordedAt,
      ...(startsSegment ? { breakBefore: true } : {}),
    });
  });
  return () => {
    stopped = true;
    stopTimer();
    if (watch !== undefined) geolocation?.clearWatch(watch);
  };
}
