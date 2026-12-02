"use client";
import { useEffect, useLayoutEffect, useReducer, useState } from "react";
import { ApiError } from "@/lib/http/apiClient";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { classifyDiaryReadFailure } from "../api/diaryReadApi";
import { useDiaryReadScope } from "./DiaryReadContext";

export function useDiaryQuery<T>(channel: string, key: string, load: () => Promise<T>, petAccessResponse = false) {
  const scope = useDiaryReadScope();
  const [revision, retry] = useReducer((value: number) => value + 1, 0);
  const [result, setResult] = useState<{ key: string; data?: T; error?: string; status?: number }>({ key: "" });
  useLayoutEffect(() => scope.subscribe(() => { setResult({ key: "" }); retry(); }), [scope]);
  useEffect(() => {
    let active = true;
    const ticket = scope.begin(channel);
    if (ticket) void load().then((data) => {
      if (active && scope.isCurrent(ticket)) setResult({ key, data });
    }).catch((cause) => {
      const current = scope.reject(ticket, classifyDiaryReadFailure(cause, petAccessResponse));
      if (active && current) setResult({ key, error: cause instanceof ApplicationError ? cause.code : "REQUEST_FAILED", status: cause instanceof ApiError ? cause.status : undefined });
    });
    return () => { active = false; scope.cancel(channel); };
  }, [scope, channel, key, load, petAccessResponse, revision]);
  return { data: result.key === key ? result.data : undefined, error: result.key === key ? result.error : undefined,
    status: result.key === key ? result.status : undefined,
    retry: () => { setResult({ key: "" }); retry(); } };
}
