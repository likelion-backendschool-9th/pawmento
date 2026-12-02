"use client";
import { createContext, useCallback, useContext, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { diaryLocationFailure, type DiaryLocationFailure } from "../api/diaryLocationApi";
import { useDiaryReadScope } from "./DiaryReadContext";

type ConsentRequest = {
  petId: string; diaryId: string; assetId: string; revision: number;
  status: "pending" | "unknown" | "refreshing" | "failed" | "done" | "unavailable";
  failure?: DiaryLocationFailure;
};
type ConsentContext = {
  request: ConsentRequest | null;
  offlineNotice: { petId: string; diaryId: string } | null;
  revoke: (petId: string, diaryId: string, assetId: string) => Promise<void>;
  acknowledge: (petId: string, diaryId: string, revision: number, result?: "loaded" | "missing") => void;
};
const Context = createContext<ConsentContext | null>(null);
export function consentBlocksEdit(request: ConsentRequest | null, petId: string, diaryId?: string, attachments: string[] = []) {
  return !!request && request.petId === petId && ["pending", "unknown", "refreshing"].includes(request.status) && (request.diaryId === diaryId || attachments.includes(request.assetId));
}

/** 업무 데이터는 저장하지 않는다. 같은 아이의 접근 재확인·상세 재조회에도 철회 결과 미확인 잠금을 보존한다. */
export function DiaryConsentBoundary({ children }: { children: React.ReactNode }) {
  const app = useApp();
  const { subscribe, getSnapshot } = useSelectedPetContext();
  const scope = useDiaryReadScope();
  const [request, setRequest] = useState<ConsentRequest | null>(null);
  const [offlineNotice, setOfflineNotice] = useState<{ petId: string; diaryId: string } | null>(null);
  const offlineRef = useRef(offlineNotice);
  const current = useRef<ConsentRequest | null>(null), mounted = useRef(false), epoch = useRef(0), revision = useRef(0);
  const controller = useRef<AbortController | null>(null);
  const publish = useCallback((value: ConsentRequest | null) => { current.current = value; if (mounted.current) setRequest(value); }, []);
  const publishOffline = useCallback((value: typeof offlineNotice) => { offlineRef.current = value; if (mounted.current) setOfflineNotice(value); }, []);
  useLayoutEffect(() => {
    mounted.current = true;
    function interrupt(clear: boolean) {
      epoch.current++; controller.current?.abort(); controller.current = null;
      const value = current.current;
      if (clear) { publish(null); publishOffline(null); }
      else if (value?.status === "pending") publish({ ...value, status: "unknown" });
    }
    const stopScope = scope.subscribe(reason => interrupt(reason === "session-lost" || reason === "pet-access-lost"));
    const stopSelection = subscribe(() => {
      const next = getSnapshot(), petId = current.current?.petId ?? offlineRef.current?.petId;
      if (["forbidden", "missing", "session-lost"].includes(next.status) || (petId && next.requestedId && petId !== next.requestedId)) interrupt(true);
    });
    const suspend = () => { if (document.hidden || !navigator.onLine) interrupt(false); };
    const online = () => publishOffline(null);
    window.addEventListener("online", online);
    document.addEventListener("visibilitychange", suspend); window.addEventListener("offline", suspend);
    return () => {
      mounted.current = false;
      // 진행 중인 최신 요청 세대를 폐기한다. DOM ref의 이전 값을 복원하는 cleanup이 아니다.
      // eslint-disable-next-line react-hooks/exhaustive-deps
      epoch.current++; controller.current?.abort();
      stopScope(); stopSelection();
      window.removeEventListener("online", online);
      document.removeEventListener("visibilitychange", suspend); window.removeEventListener("offline", suspend);
    };
  }, [scope, subscribe, getSnapshot, publish, publishOffline]);
  const accountId = app.account!.id, generation = app.sessionGeneration;
  const { isHttpSessionCurrent } = app;
  async function revoke(petId: string, diaryId: string, assetId: string) {
    const selected = getSnapshot(), previous = current.current;
    if (!mounted.current || document.hidden || selected.status !== "ready" || selected.pet?.id !== petId || !isHttpSessionCurrent(accountId, generation)) return;
    if (!navigator.onLine) { publishOffline({ petId, diaryId }); return; }
    if (previous && (["pending", "refreshing"].includes(previous.status) || (previous.status === "unknown" && (previous.petId !== petId || previous.diaryId !== diaryId || previous.assetId !== assetId)))) return;
    const ticket = scope.begin("diary-consent-revoke");
    if (!ticket || ticket.petId !== petId) return;
    publishOffline(null);
    const token = epoch.current;
    const value: ConsentRequest = { petId, diaryId, assetId, status: "pending", revision: previous?.petId === petId && previous.diaryId === diaryId ? previous.revision : 0 };
    const abort = new AbortController(); controller.current = abort; publish(value);
    const valid = () => mounted.current && token === epoch.current && current.current === value && scope.isCurrent(ticket) && isHttpSessionCurrent(accountId, generation);
    try {
      await app.dependencies.diaryLocation.revoke(petId, assetId, abort.signal);
      if (valid()) publish({ ...value, status: "refreshing", revision: ++revision.current });
    } catch (cause) {
      const failure = diaryLocationFailure(cause);
      if (failure === "unauthorized") scope.reject(ticket, "session-lost");
      if (valid()) publish({ ...value, status: failure === "unknown" || previous?.status === "unknown" ? "unknown" : "failed", failure });
    } finally {
      if (controller.current === abort) controller.current = null;
    }
  }
  const acknowledge = useCallback((petId: string, diaryId: string, observedRevision: number, result: "loaded" | "missing" = "loaded") => {
    const value = current.current, selected = getSnapshot();
    if (selected.status !== "ready" || selected.pet?.id !== petId || !isHttpSessionCurrent(accountId, generation)) return;
    if (value?.petId === petId && value.diaryId === diaryId && value.status === "refreshing" && value.revision === observedRevision) publish({ ...value, status: result === "missing" ? "unavailable" : "done" });
  }, [publish, getSnapshot, isHttpSessionCurrent, accountId, generation]);
  return <Context.Provider value={{ request, offlineNotice, revoke, acknowledge }}>{children}</Context.Provider>;
}
export function useDiaryConsent() {
  const value = useContext(Context);
  if (!value) throw Error("DiaryConsentBoundary is required");
  return value;
}
