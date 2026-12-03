"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useDiaryReadScope } from "../../diary/hooks/DiaryReadContext";
import { questionWriteFailure, type QuestionWriteFailure } from "../api/questionWriteApi";

/** 쓰기 결과가 불명확하면 재전송을 잠그고 조회 확인만 허용한다. */
export function useQuestionMutation(petId: string, mode: string) {
  const app = useApp(), scope = useDiaryReadScope();
  const { getSnapshot, subscribeAccess } = useSelectedPetContext();
  const mounted = useRef(false), pending = useRef(false), locked = useRef(false), accessEpoch = useRef(0);
  const [busy, setBusy] = useState(false), [failure, setFailure] = useState<QuestionWriteFailure | null>(null);
  const accountId = app.account!.id, sessionGeneration = app.sessionGeneration;
  useLayoutEffect(() => { mounted.current = true; return () => { mounted.current = false; scope.cancel("question-write"); }; }, [scope]);
  useLayoutEffect(() => subscribeAccess((event, id) => { if (event === "pet-access-lost" && id === petId) accessEpoch.current++; }), [subscribeAccess, petId]);
  async function run<T>(request: () => Promise<T>, success: (result: T) => void) {
    const selected = getSnapshot();
    if (pending.current || locked.current || selected.status !== "ready" || selected.pet?.id !== petId || selected.pet.mode !== mode || !app.isHttpSessionCurrent(accountId, sessionGeneration)) return;
    const ticket = scope.begin("question-write"); if (!ticket || ticket.petId !== petId) return;
    const epoch = accessEpoch.current;
    const sessionCurrent = () => app.isHttpSessionCurrent(accountId, sessionGeneration);
    const visible = () => mounted.current && sessionCurrent() && epoch === accessEpoch.current && scope.isCurrent(ticket) && getSnapshot().status === "ready" && getSnapshot().pet?.id === petId && getSnapshot().pet?.mode === mode;
    pending.current = true; setBusy(true); setFailure(null);
    try {
      const result = await request();
      if (visible()) success(result);
      else if (mounted.current && sessionCurrent() && epoch === accessEpoch.current) { locked.current = true; setFailure("unknown"); }
    } catch (cause) {
      const error = questionWriteFailure(cause);
      if (error === "unauthorized") scope.reject(ticket, "session-lost");
      if (visible()) { locked.current = error === "unknown"; setFailure(error); }
      else if (mounted.current && sessionCurrent() && epoch === accessEpoch.current) { locked.current = true; setFailure("unknown"); }
    } finally { pending.current = false; if (mounted.current) setBusy(false); }
  }
  return { busy, failure, run, clearAfterReview: () => { if (!locked.current && !pending.current) setFailure(null); } };
}
