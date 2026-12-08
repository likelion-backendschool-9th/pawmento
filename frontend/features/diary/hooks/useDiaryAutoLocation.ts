"use client";
import { useCallback, useEffect, useLayoutEffect, useReducer, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useDiaryReadScope } from "./DiaryReadContext";
import { diaryLocationFailure, type DiaryLocationFailure } from "../api/diaryLocationApi";
import type { DiaryLocationCandidate } from "../types/DiaryLocation";

type Result = { key: string; candidate?: DiaryLocationCandidate; error?: DiaryLocationFailure };
/** 후보는 최종 첨부·최초 version·선택 세대에만 연결한다. */
export function useDiaryAutoLocation(input: {
  petId: string; mode: string; diaryId?: string; version?: number; ids: string[];
  enabled: boolean; explicitAuto: boolean; blocked: boolean; eligibleWithoutCandidate: boolean; attachmentRevision: number; selectionRevision: number;
}) {
  const { dependencies } = useApp(), scope = useDiaryReadScope();
  const { confirm } = useSelectedPetContext();
  const [revision, refresh] = useReducer((n: number) => n + 1, 0);
  const [result, setResult] = useState<Result>({ key: "" });
  const { petId, diaryId, version, mode, enabled, explicitAuto, blocked, eligibleWithoutCandidate } = input;
  const idsKey = JSON.stringify(input.ids);
  const key = JSON.stringify([petId, mode, diaryId, version, idsKey, input.attachmentRevision, input.selectionRevision, revision]);
  useLayoutEffect(() => scope.subscribe(() => { setResult({ key: "" }); refresh(); }), [scope]);
  useEffect(() => {
    const suspend = () => { setResult({ key: "" }); refresh(); if (!document.hidden && navigator.onLine) void confirm(petId); };
    window.addEventListener("offline", suspend); window.addEventListener("online", suspend);
    document.addEventListener("visibilitychange", suspend);
    return () => { window.removeEventListener("offline", suspend); window.removeEventListener("online", suspend); document.removeEventListener("visibilitychange", suspend); };
  }, [confirm, petId]);
  useEffect(() => {
    if (!enabled || blocked || document.hidden || !navigator.onLine) return;
    const ticket = scope.begin("diary-auto-candidate");
    if (!ticket || ticket.petId !== petId) return;
    const controller = new AbortController(); let active = true;
    void dependencies.diaryLocation.candidate({ petId, attachmentIds: JSON.parse(idsKey), ...(diaryId === undefined ? {} : { diaryId, version }) }, controller.signal).then(candidate => {
      if (active && scope.isCurrent(ticket)) setResult({ key, candidate });
    }).catch(cause => {
      const error = diaryLocationFailure(cause);
      const accepted = scope.reject(ticket, error === "unauthorized" ? "session-lost" : "request-failed");
      if (active && accepted && !controller.signal.aborted) setResult({ key, error });
    });
    return () => { active = false; controller.abort(); scope.cancel("diary-auto-candidate"); };
  }, [dependencies.diaryLocation, scope, enabled, blocked, petId, diaryId, version, idsKey, key]);
  const retry = useCallback(() => { setResult({ key: "" }); refresh(); }, []);
  const current = result.key === key && !blocked ? result : undefined;
  const candidate = current?.candidate;
  const error = current?.error;
  return { candidate, error, loading: enabled && candidate === undefined && !error,
    blocked: enabled && (blocked || !current || candidate === undefined || !!error || (candidate === null && explicitAuto && !eligibleWithoutCandidate)),
    retry };
}
