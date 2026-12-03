"use client";
import { useEffect, useReducer, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { questionReadFailure } from "../api/questionReadApi";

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
      const failure = questionReadFailure(cause);
      // 화면 전환 이후라도 같은 인증 세대의 401은 처리한다.
      if (failure === "SESSION_LOST" && sessionCurrent()) { expire(); return; }
      if (!current() || controller.signal.aborted) return;
      if (failure === "FORBIDDEN" && selected.pet) { denyAccess(selected.pet.id); return; }
      setResult({ key, error: failure });
    });
    return () => { active = false; controller.abort(); disconnect(); };
  }, [key, load, revision, account, sessionGeneration, isHttpSessionCurrent, getSnapshot, subscribeAccess, expire, denyAccess]);
  return { data: result.key === key ? result.data : undefined, error: result.key === key ? result.error : undefined,
    retry: () => { setResult({ key: "" }); retry(); } };
}
