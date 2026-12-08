"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { MapPoint } from "../types/MapBounds";
import { MAX_ACCURACY_METERS } from "../utils/observeWalk";
import { previewPermissionAction } from "../utils/walkPreview";

export type WalkPreview = { point: MapPoint; accuracy: number };
type PreviewState = "checking" | "permission" | "unavailable" | "weak" | "ready";

export function useWalkPreview(enabled: boolean) {
  const [reading, setReading] = useState<{ state: PreviewState; fix?: WalkPreview }>({ state: "checking" });

  const request = useRef(0);
  const invalidate = useCallback(() => { request.current++; }, []);
  const retry = useCallback(() => {
    if (!enabled || !navigator.geolocation) return;
    const id = ++request.current;
    setReading((value) => ({ ...value, state: "checking" }));
    navigator.geolocation.getCurrentPosition(({ coords }) => {
      if (request.current !== id) return;
      const { latitude, longitude, accuracy } = coords;
      if (![latitude, longitude, accuracy].every(Number.isFinite) || Math.abs(latitude) > 90 ||
          Math.abs(longitude) > 180 || accuracy < 0) {
        setReading((value) => ({ ...value, state: "weak" }));
        return;
      }
      setReading({
        state: accuracy <= MAX_ACCURACY_METERS ? "ready" : "weak",
        fix: { point: { latitude, longitude }, accuracy },
      });
    }, (error) => {
      if (request.current !== id) return;
      setReading((value) => ({ ...value, state: error.code === 1 ? "unavailable" : "weak" }));
    }, { enableHighAccuracy: true, maximumAge: 0, timeout: 10_000 });
  }, [enabled]);

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    const initialRequest = request.current;
    let permission: PermissionStatus | undefined;
    const update = (value: typeof reading) => { if (!cancelled) setReading(value); };
    const read = (initial = false) => {
      const action = previewPermissionAction(permission?.state, initial);
      if (action === "request") { retry(); return; }
      invalidate();
      update({ state: action });
    };
    const onChange = () => read();
    const setup = async () => {
      if (!navigator.geolocation) { update({ state: "unavailable" }); return; }
      try {
        permission = await navigator.permissions?.query({ name: "geolocation" });
      } catch {
        permission = undefined;
      }
      if (cancelled) return;
      permission?.addEventListener("change", onChange);
      if (request.current === initialRequest) read(true);
    };
    void setup();
    return () => { cancelled = true; invalidate(); permission?.removeEventListener("change", onChange); };
  }, [enabled, retry, invalidate]);

  return { ...(enabled ? reading : { state: "permission" as const }), retry };
}
