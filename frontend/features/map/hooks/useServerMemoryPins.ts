"use client";
import { useEffect, useLayoutEffect, useReducer, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useDiaryReadScope } from "../../diary/hooks/DiaryReadContext";
import type { MapBounds } from "../types/MapBounds";
import type { MapPinList } from "../types/MapPin";

/** 서버 핀만 조회하며 화면/영역/접근 변경 시 이전 결과를 숨긴다. */
export function useServerMemoryPins(petId: string, mode: string, bounds: MapBounds | null, enabled: boolean) {
  const { dependencies } = useApp(), scope = useDiaryReadScope();
  const { confirm } = useSelectedPetContext();
  const [revision, refresh] = useReducer((n: number) => n + 1, 0);
  const [foreground, setForeground] = useState(true);
  const [result, setResult] = useState<{ key: string; data?: MapPinList; error?: string }>({ key: "" });
  const area = bounds ? JSON.stringify(bounds) : "";
  const key = JSON.stringify([petId, mode, area, revision]);
  useLayoutEffect(() => scope.subscribe(() => { setResult({ key: "" }); refresh(); }), [scope]);
  useEffect(() => {
    const resume = () => {
      const visible = !document.hidden && navigator.onLine;
      setForeground(visible); setResult({ key: "" }); refresh();
    };
    // focus/visibility 접근 재확인은 SelectedServerPetProvider가 담당한다.
    const reconnect = () => { resume(); if (!document.hidden && navigator.onLine) void confirm(petId); };
    document.addEventListener("visibilitychange", resume);
    window.addEventListener("focus", resume); window.addEventListener("offline", resume); window.addEventListener("online", reconnect);
    return () => { document.removeEventListener("visibilitychange", resume); window.removeEventListener("focus", resume); window.removeEventListener("offline", resume); window.removeEventListener("online", reconnect); };
  }, [confirm, petId]);
  useEffect(() => {
    if (!enabled || !foreground || !area) return;
    const ticket = scope.begin("memory-pin-read"); if (!ticket || ticket.petId !== petId) return;
    const controller = new AbortController(); let active = true;
    const timer = setTimeout(() => {
      void dependencies.memoryPins.listPins(petId, JSON.parse(area), undefined, controller.signal).then(data => {
        if (active && scope.isCurrent(ticket)) setResult({ key, data });
      }).catch(cause => {
        const error = dependencies.memoryPins.failure(cause);
        const accepted = scope.reject(ticket, error === "session-lost" || error === "pet-access-lost" ? error : "request-failed");
        if (active && accepted && !controller.signal.aborted) setResult({ key, error });
      });
    }, 250);
    return () => { active = false; clearTimeout(timer); controller.abort(); scope.cancel("memory-pin-read"); };
  }, [dependencies.memoryPins, scope, petId, key, area, enabled, foreground]);
  const current = enabled && foreground && result.key === key ? result : undefined;
  return { key, data: current?.data, error: current?.error, offline: !foreground,
    retry: () => { setResult({ key: "" }); refresh(); } };
}
