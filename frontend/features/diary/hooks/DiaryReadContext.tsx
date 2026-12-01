"use client";
import { createContext, useContext, useLayoutEffect, useState, useCallback } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { connectDiaryReadAccess } from "../utils/connectDiaryReadAccess";
import { createDiaryReadScope, type DiaryReadContext } from "./diaryReadScope";

const Context = createContext<ReturnType<typeof createDiaryReadScope> | null>(null);
export function DiaryReadBoundary({ children }: { children: React.ReactNode }) {
  const { account, sessionReady, sessionSource, sessionGeneration, isHttpSessionCurrent } = useApp();
  const { state, getSnapshot, subscribeAccess, expire, denyAccess } = useSelectedPetContext();
  const accountId = account!.id;
  const current = useCallback((): DiaryReadContext => {
    const selected = getSnapshot();
    return { source: sessionSource, sessionReady, accountId,
      petReady: selected.status === "ready", petId: selected.pet?.id ?? selected.requestedId };
  }, [getSnapshot, sessionSource, sessionReady, accountId]);
  const [scope] = useState(() => createDiaryReadScope(current()));
  useLayoutEffect(() => {
    const disconnect = connectDiaryReadAccess(scope, { subscribeAccess, expire, denyAccess }, current,
      () => isHttpSessionCurrent(accountId, sessionGeneration));
    return () => { disconnect(); scope.setContext({ ...current(), source: null, sessionReady: false, petReady: false }); };
  }, [scope, subscribeAccess, getSnapshot, expire, denyAccess, accountId, sessionGeneration, isHttpSessionCurrent, current]);
  useLayoutEffect(() => { scope.setContext(current());
  }, [scope, current, state.status, state.pet?.id, state.requestedId]);
  return <Context.Provider value={scope}>{children}</Context.Provider>;
}
export function useDiaryReadScope() {
  const value = useContext(Context);
  if (!value) throw Error("DiaryReadBoundary is required");
  return value;
}
