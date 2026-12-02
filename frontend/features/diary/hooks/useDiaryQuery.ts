"use client";
import { useEffect, useLayoutEffect, useReducer, useState } from "react";
import { classifyDiaryReadFailure, diaryReadError } from "../api/diaryReadApi";
import { useDiaryReadScope } from "./DiaryReadContext";

export function useDiaryQuery<T>(channel: string, key: string, load: () => Promise<T>, petAccessResponse = false) {
  const scope = useDiaryReadScope();
  const [revision, retry] = useReducer((value: number) => value + 1, 0);
  const [result, setResult] = useState<{ key: string; data?: T; error?: string; notFound?: boolean }>({ key: "" });
  useLayoutEffect(() => scope.subscribe(() => { setResult({ key: "" }); retry(); }), [scope]);
  useEffect(() => {
    let active = true;
    const ticket = scope.begin(channel);
    if (ticket) void load().then((data) => {
      if (active && scope.isCurrent(ticket)) setResult({ key, data });
    }).catch((cause) => {
      const current = scope.reject(ticket, classifyDiaryReadFailure(cause, petAccessResponse));
      if (active && current) setResult({ key, ...diaryReadError(cause) });
    });
    return () => { active = false; scope.cancel(channel); };
  }, [scope, channel, key, load, petAccessResponse, revision]);
  return { data: result.key === key ? result.data : undefined, error: result.key === key ? result.error : undefined,
    notFound: result.key === key ? result.notFound : undefined,
    retry: () => { setResult({ key: "" }); retry(); } };
}
