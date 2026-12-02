"use client";
import { createContext, useCallback, useContext, useLayoutEffect, useRef, useState } from "react";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import type { DiarySubmission } from "../utils/submissionCheck";
const Context = createContext<{ submission: DiarySubmission | null; remember: (value: DiarySubmission | null) => void; observe: (ids: string[]) => void; knownIds: () => string[] } | null>(null);
/** 명시적인 결과 확인 흐름에만 남기는 읽기 전용 제출 스냅샷. */
export function DiarySubmissionBoundary({ children }: { children: React.ReactNode }) {
  const [submission, remember] = useState<DiarySubmission | null>(null);
  const seen = useRef(new Set<string>());
  const observe = useCallback((ids: string[]) => { ids.forEach(id => seen.current.add(id)); }, []);
  const knownIds = useCallback(() => [...seen.current], []);
  const { subscribe, getSnapshot } = useSelectedPetContext();
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (["forbidden", "missing", "session-lost"].includes(next.status)) { seen.current.clear(); remember(null); }
    else remember(old => old && next.requestedId && old.petId !== next.requestedId ? null : old);
  }), [subscribe, getSnapshot]);
  return <Context.Provider value={{ submission, remember, observe, knownIds }}>{children}</Context.Provider>;
}
export function useDiarySubmission() { const context = useContext(Context); if (!context) throw Error("DiarySubmissionBoundary is required"); return context; }
