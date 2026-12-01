"use client";
import { useCallback, useEffect, useLayoutEffect, useReducer, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { classifyDiaryReadFailure } from "../api/diaryReadApi";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { appendDiaryPage } from "../utils/diaryReadView";
import { useDiaryReadScope } from "./DiaryReadContext";

export function useDiaryPages(petId: string, date?: string) {
  const { dependencies } = useApp();
  const scope = useDiaryReadScope();
  const key = `${petId}:${date ?? "all"}`;
  const [revision, reload] = useReducer((v: number) => v + 1, 0);
  const [result, setResult] = useState({ key: "", items: [] as DiaryReadEntry[], next: 0, hasMore: false, loading: true, error: false });
  const latest = useRef(result);
  const pending = useRef(false);
  useLayoutEffect(() => { latest.current = result; }, [result]);
  useLayoutEffect(() => scope.subscribe(() => { pending.current = false; setResult({ key: "", items: [], next: 0, hasMore: false, loading: true, error: false }); reload(); }), [scope]);
  const request = useCallback((page: number, current: () => boolean) => {
    const ticket = scope.begin("diary-list");
    if (!ticket) return;
    pending.current = true;
    return dependencies.diaryRead.list({ petId, date, page, size: 9 }).then((response) => {
      if (current() && scope.isCurrent(ticket)) setResult((old) => ({ key, items: appendDiaryPage(page === 0 ? [] : old.items, response), next: page + 1, hasMore: page + 1 < response.totalPages, loading: false, error: false }));
    }).catch((cause) => {
      const accepted = scope.reject(ticket, classifyDiaryReadFailure(cause, true));
      if (current() && accepted) setResult((old) => ({ ...(old.key === key ? old : { key, items: [], next: 0, hasMore: false }), loading: false, error: true }));
    }).finally(() => { if (current() && scope.isCurrent(ticket)) pending.current = false; });
  }, [dependencies.diaryRead, scope, key, petId, date]);
  useEffect(() => {
    let active = true;
    void request(0, () => active);
    return () => { active = false; pending.current = false; scope.cancel("diary-list"); };
  }, [request, scope, revision]);
  const resultForKey = result.key === key ? result : { key, items: [], next: 0, hasMore: false, loading: true, error: false };
  return { ...resultForKey, more: () => {
    const shown = latest.current;
    if (pending.current || shown.key !== key || (!shown.error && !shown.hasMore)) return;
    setResult((old) => ({ ...old, loading: true, error: false }));
    void request(shown.next, () => latest.current.key === key);
  } };
}
