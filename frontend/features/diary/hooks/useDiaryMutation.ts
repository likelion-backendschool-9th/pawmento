"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { diaryWriteFailure, type DiaryWriteFailure } from "../api/diaryWriteApi";
import { useDiaryReadScope } from "./DiaryReadContext";

/** 중복 제출과 화면 수명만 관리한다. 업무상 쓰기 판정은 서버에서 수행한다. */
export function useDiaryMutation(petId: string, operation: "create" | "edit" | "delete") {
  const app = useApp();
  const { getSnapshot, subscribe, subscribeAccess } = useSelectedPetContext();
  const scope = useDiaryReadScope();
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<DiaryWriteFailure | null>(null);
  const pending = useRef(false), mounted = useRef(false), accessEpoch = useRef(0);
  const accountId = app.account!.id, generation = app.sessionGeneration;
  useLayoutEffect(() => { mounted.current = true; return () => { mounted.current = false; scope.cancel("diary-write"); }; }, [scope]);
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (["forbidden", "missing", "session-lost"].includes(next.status)) {
      accessEpoch.current++; setFailure(null);
    }
  }), [subscribe, getSnapshot]);
  useLayoutEffect(() => subscribeAccess((event, id) => {
    if (event === "pet-access-lost" && id === petId) setFailure(null);
    if (event === "pet-confirmed" && id === petId) setFailure(old => old === "forbidden" ? null : old);
  }), [subscribeAccess, petId]);
  async function run<T>(request: () => Promise<T>, success: (value: T) => void, uncertain?: () => void, rejected?: (failure: DiaryWriteFailure) => void) {
    const selected = getSnapshot();
    if (pending.current || selected.status !== "ready" || selected.pet?.id !== petId || !app.isHttpSessionCurrent(accountId, generation)) return;
    const ticket = scope.begin("diary-write");
    if (!ticket || ticket.petId !== petId) return;
    const epoch = accessEpoch.current;
    pending.current = true; setBusy(true); setFailure(null);
    const visible = () => mounted.current && epoch === accessEpoch.current && scope.isCurrent(ticket) && getSnapshot().status === "ready" && getSnapshot().pet?.id === petId && app.isHttpSessionCurrent(accountId, generation);
    try {
      const value = await request();
      if (visible()) success(value);
      else if (mounted.current && epoch === accessEpoch.current) { setFailure(operation !== "delete" ? "unknown" : "failed"); if (operation !== "delete") uncertain?.(); }
    } catch (cause) {
      const error = diaryWriteFailure(cause, operation);
      // 401은 같은 세션의 다른 화면에서도 공통 만료로 반영한다.
      if (error === "unauthorized") scope.reject(ticket, "session-lost");
      if (visible()) { setFailure(error); if (error === "unknown") uncertain?.(); else rejected?.(error); }
      else if (mounted.current && epoch === accessEpoch.current) { setFailure(operation !== "delete" ? "unknown" : "failed"); if (operation !== "delete") uncertain?.(); }
    } finally {
      pending.current = false;
      if (mounted.current) setBusy(false);
    }
  }
  return { busy, failure, run, reviewEditConflict: () => { if (operation === "edit" && failure === "conflict") setFailure(null); }, reviewCreateConflict: () => { if (operation === "create" && failure === "conflict") setFailure(null); } };
}
