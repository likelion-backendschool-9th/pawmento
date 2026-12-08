"use client";
import { useCallback, useEffect, useState } from "react";
import type { MapPoint } from "@/features/map/types/MapBounds";
import { headingChanged, pickHeading, sensorHeading, travelHeading } from "../utils/walkHeading";

type OrientationEventWithCompass = DeviceOrientationEvent & { webkitCompassHeading?: number };
type OrientationPermission = { requestPermission?: () => Promise<"granted" | "denied"> };

// 내 위치 점 앞 빛줄기의 방향(#1007-R2). 방향 센서 → GPS 진행 방향 → 없음 순서로 고른다.
// iPhone은 방향 권한을 사용자가 누른 순간에만 물을 수 있어, "내 위치" 버튼을 누를 때 enable()로 묻는다.
export function useWalkHeading(points: readonly (MapPoint & { breakBefore?: boolean })[]) {
  const [sensor, setSensor] = useState<number | null>(null);
  // iPhone에서 방향 권한을 받았는지. 권한을 묻지 않는 기기(안드로이드 등)는 처음부터 듣는다
  const [granted, setGranted] = useState(false);

  useEffect(() => {
    const Orientation = orientationApi();
    if (!Orientation || (typeof Orientation.requestPermission === "function" && !granted)) return;
    let shown: number | null = null;
    let absoluteSeen = false;
    const read = (event: Event) => {
      const orientation = event as OrientationEventWithCompass;
      if (event.type === "deviceorientationabsolute") absoluteSeen = true;
      else if (absoluteSeen) return; // 절대 방향을 받는 기기는 상대 방향 이벤트를 무시한다
      const next = sensorHeading(
        { webkitCompassHeading: orientation.webkitCompassHeading, alpha: orientation.alpha, absolute: orientation.absolute || event.type === "deviceorientationabsolute" },
        screen.orientation?.angle ?? 0,
      );
      if (next === null || !headingChanged(shown, next)) return;
      shown = next;
      setSensor(next);
    };
    window.addEventListener("deviceorientationabsolute", read);
    window.addEventListener("deviceorientation", read);
    return () => {
      window.removeEventListener("deviceorientationabsolute", read);
      window.removeEventListener("deviceorientation", read);
    };
  }, [granted]);

  const enable = useCallback(() => {
    const Orientation = orientationApi();
    if (!Orientation || granted || typeof Orientation.requestPermission !== "function") return;
    // 거절하면 GPS 진행 방향만 쓴다
    Orientation.requestPermission().then((state) => { if (state === "granted") setGranted(true); }, () => {});
  }, [granted]);

  return { heading: pickHeading(sensor, travelHeading(points)), enable };
}

function orientationApi(): OrientationPermission | undefined {
  return (window as unknown as { DeviceOrientationEvent?: OrientationPermission }).DeviceOrientationEvent;
}
