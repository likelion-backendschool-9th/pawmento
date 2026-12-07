"use client";

import { useEffect, useState } from "react";
import type { MapPoint } from "../types/MapBounds";
import { MAX_ACCURACY_METERS } from "../utils/observeWalk";

export type WalkPreview = { point: MapPoint; accuracy: number };
type PreviewState = "checking" | "permission" | "unavailable" | "weak" | "ready";

export function useWalkPreview(enabled: boolean) {
  const [reading, setReading] = useState<{ state: PreviewState; fix?: WalkPreview }>({ state: "checking" });

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    let permission: PermissionStatus | undefined;
    let requestId = 0;
    const update = (value: typeof reading) => { if (!cancelled) setReading(value); };
    const read = () => {
      const id = ++requestId;
      if (permission?.state !== "granted") {
        update({ state: permission?.state === "denied" ? "unavailable" : "permission" });
        return;
      }
      update({ state: "checking" });
      navigator.geolocation.getCurrentPosition(({ coords }) => {
        if (id !== requestId) return;
        const { latitude, longitude, accuracy } = coords;
        if (![latitude, longitude, accuracy].every(Number.isFinite) || accuracy < 0 || accuracy > MAX_ACCURACY_METERS) {
          update({ state: "weak" });
          return;
        }
        update({ state: "ready", fix: { point: { latitude, longitude }, accuracy } });
      }, () => { if (id === requestId) update({ state: "weak" }); }, { enableHighAccuracy: true, maximumAge: 0, timeout: 7000 });
    };
    const setup = async () => {
      if (!navigator.geolocation) { update({ state: "unavailable" }); return; }
      try {
        permission = await navigator.permissions?.query({ name: "geolocation" });
      } catch {
        update({ state: "permission" });
        return;
      }
      if (cancelled) return;
      permission?.addEventListener("change", read);
      read();
    };
    void setup();
    return () => { cancelled = true; permission?.removeEventListener("change", read); };
  }, [enabled]);

  return enabled ? reading : { state: "permission" as const };
}
