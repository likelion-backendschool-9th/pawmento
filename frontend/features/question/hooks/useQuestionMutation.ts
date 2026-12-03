"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useDiaryReadScope } from "../../diary/hooks/DiaryReadContext";
import { questionWriteFailure, type QuestionWriteFailure } from "../api/questionWriteApi";

/** 쓰기 결과가 불명확하면 조회 확인과 명시적인 초안 복구 전까지 재전송을 잠근다. */
export function useQuestionMutation(petId: string, mode: string) {
  const app = useApp(), scope = useDiaryReadScope();
  const { getSnapshot, subscribe, subscribeAccess } = useSelectedPetContext();
  const mounted = useRef(false), pending = useRef(false), locked = useRef(false), accessEpoch = useRef(0);
  const waiting = useRef<(() => void) | null>(null);
  const [busy, setBusy] = useState(false), [failure, setFailure] = useState<QuestionWriteFailure | null>(null);
  const accountId = app.account!.id, sessionGeneration = app.sessionGeneration;
  useLayoutEffect(() => { mounted.current = true; return () => { mounted.current = false; waiting.current?.(); scope.cancel("question-write"); }; }, [scope]);
  useLayoutEffect(() => subscribeAccess((event, id) => { if (event === "pet-access-lost" && id === petId) accessEpoch.current++; }), [subscribeAccess, petId]);
  async function run<T>(request: () => Promise<T>, success: (result: T) => void, rejected?: (failure: QuestionWriteFailure) => void) {
    const selected = getSnapshot();
    if (pending.current || locked.current || selected.status !== "ready" || selected.pet?.id !== petId || selected.pet.mode !== mode || !app.isHttpSessionCurrent(accountId, sessionGeneration)) return;
    const ticket = scope.begin("question-write"); if (!ticket || ticket.petId !== petId) return;
    const epoch = accessEpoch.current;
    const sessionCurrent = () => app.isHttpSessionCurrent(accountId, sessionGeneration);
    // 같은 아이 재확인은 조회 티켓을 갱신하지만 이미 확인된 쓰기 응답을 무효화하지 않는다.
    const retained = () => mounted.current && sessionCurrent() && epoch === accessEpoch.current;
    const visible = () => retained() && getSnapshot().status === "ready" && getSnapshot().pet?.id === petId && getSnapshot().pet?.mode === mode;
    async function confirmed() {
      const checking = () => retained() && getSnapshot().status === "loading" && getSnapshot().requestedId === petId;
      if (checking()) await new Promise<void>(resolve => {
        let stop = () => {};
        const finish = () => { stop(); waiting.current = null; resolve(); };
        stop = subscribe(() => { if (!checking()) finish(); });
        waiting.current = finish;
        if (!checking()) finish();
      });
      return visible();
    }
    pending.current = true; setBusy(true); setFailure(null);
    try {
      const result = await request();
      if (await confirmed()) success(result);
      else if (mounted.current && sessionCurrent() && epoch === accessEpoch.current) { locked.current = true; setFailure("unknown"); }
    } catch (cause) {
      const error = questionWriteFailure(cause);
      if (error !== "unknown") rejected?.(error);
      if (error === "unauthorized") scope.reject(ticket, "session-lost");
      if (await confirmed()) { locked.current = error === "unknown"; setFailure(error); }
      else if (mounted.current && sessionCurrent() && epoch === accessEpoch.current) { locked.current = true; setFailure("unknown"); }
    } finally { pending.current = false; if (mounted.current) setBusy(false); }
  }
  return { busy, failure, run,
    // 회차 조회로 내 답변 부재를 확인한 뒤, 사용자가 초안 복구를 선택했을 때만 호출한다.
    resumeAfterAbsentAnswer: () => {
      const selected = getSnapshot();
      if (!locked.current || pending.current || !mounted.current || !app.isHttpSessionCurrent(accountId, sessionGeneration) || selected.status !== "ready" || selected.pet?.id !== petId || selected.pet.mode !== mode) return false;
      locked.current = false; setFailure(null); return true;
    },
    clearAfterReview: () => { if (!locked.current && !pending.current) setFailure(null); } };
}
