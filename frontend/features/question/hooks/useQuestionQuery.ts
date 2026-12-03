"use client";
import { useEffect, useReducer, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ApiError } from "@/lib/http/apiClient";

/** 현재 계정·아이·모드의 조회 결과만 표시한다. */
export function useQuestionQuery<T>(key: string, load: (signal: AbortSignal) => Promise<T>) {
  const { account, sessionGeneration, isHttpSessionCurrent } = useApp();
  const { getSnapshot, subscribeAccess, expire, denyAccess } = useSelectedPetContext();
  const [revision, retry] = useReducer((v: number) => v + 1, 0);
  const [result, setResult] = useState<{ key: string; data?: T; error?: string }>({ key: "" });
  useEffect(() => {
    const controller = new AbortController();
    const selected = getSnapshot();
    const accountId = account!.id;
    let active = true;
    const sessionCurrent = () => isHttpSessionCurrent(accountId, sessionGeneration);
    const current = () => { const now = getSnapshot(); return active && sessionCurrent() && now.status === "ready" && now.pet?.id === selected.pet?.id && now.pet?.mode === selected.pet?.mode; };
    const disconnect = subscribeAccess(() => { active = false; controller.abort(); setResult({ key: "" }); retry(); });
    if (selected.status === "ready") void load(controller.signal).then(data => {
      if (current()) setResult({ key, data });
    }).catch(cause => {
      // 화면 전환 이후라도 같은 인증 세대의 401은 처리한다.
      if (cause instanceof ApiError && cause.status === 401 && sessionCurrent()) { expire(); return; }
      if (!current() || controller.signal.aborted) return;
      if (cause instanceof ApiError && cause.status === 403 && selected.pet) { denyAccess(selected.pet.id); return; }
      setResult({ key, error: cause instanceof ApiError && cause.status === 404 ? "NOT_FOUND" : "RETRY" });
    });
    return () => { active = false; controller.abort(); disconnect(); };
  }, [key, load, revision, account, sessionGeneration, isHttpSessionCurrent, getSnapshot, subscribeAccess, expire, denyAccess]);
  return { data: result.key === key ? result.data : undefined, error: result.key === key ? result.error : undefined,
    retry: () => { setResult({ key: "" }); retry(); } };
}
