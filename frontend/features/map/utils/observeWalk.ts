import type { MapPoint } from "../types/MapBounds.ts";
import type { WalkPoint } from "../types/Walk.ts";
import { SAMPLE_INTERVAL_MS } from "./walk.ts";

type Options = {
  geolocation?: Pick<Geolocation, "watchPosition" | "clearWatch">;
  now: () => number;
  interval: (tick: () => void) => () => void;
  onTick: (time: number) => void;
  onLocation: (state: "waiting" | "ok" | "denied") => void;
  onPoint: (point: WalkPoint) => void;
};

export function observeWalk({ geolocation, now, interval, onTick, onLocation, onPoint }: Options) {
  let latest: MapPoint | null = null;
  let lastSampleAt: number | null = null;
  let stopped = false;
  onLocation("waiting");
  const watch = geolocation?.watchPosition(
    ({ coords: { latitude, longitude } }) => {
      if (stopped) return;
      latest = { latitude, longitude };
      onLocation("ok");
    },
    (error) => {
      if (stopped) return;
      latest = null;
      onLocation(error.code === error.PERMISSION_DENIED ? "denied" : "waiting");
    },
    { enableHighAccuracy: true, maximumAge: 5000 },
  );
  const stopTimer = interval(() => {
    if (stopped) return;
    const time = now();
    onTick(time);
    if (!latest || (lastSampleAt !== null && time - lastSampleAt < SAMPLE_INTERVAL_MS)) return;
    lastSampleAt = time;
    onPoint({ ...latest, recordedAt: new Date(time).toISOString() });
  });
  return () => {
    stopped = true;
    stopTimer();
    if (watch !== undefined) geolocation?.clearWatch(watch);
  };
}
