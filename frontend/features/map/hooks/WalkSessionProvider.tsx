"use client";

import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useWalkSession } from "./useWalkSession";

type Session = ReturnType<typeof useWalkSession>;
const WalkSessionContext = createContext<{
  petId: string | null;
  session: Session;
  select: (petId: string) => void;
  revoke: (petId: string) => void;
} | null>(null);

export function WalkSessionProvider({ children }: { children: React.ReactNode }) {
  const { account, sessionSource, sessionReady, sessionError, recoveryAction } = useApp();
  const enabled = Boolean(account && sessionReady && !sessionError && recoveryAction !== "sign-out");
  const identity = account && sessionSource ? { id: account.id, source: sessionSource } : null;
  const recovering = !identity && recoveryAction !== "sign-out" && (!sessionReady || Boolean(sessionError));
  const [previous, setPrevious] = useState(identity);
  const owner = recovering ? previous : identity;
  if (owner?.id !== previous?.id || owner?.source !== previous?.source) setPrevious(owner);
  return (
    <WalkSessionScope key={owner ? JSON.stringify([owner.source, owner.id]) : "signed-out"} owner={owner?.id ?? null} enabled={enabled}>
      {children}
    </WalkSessionScope>
  );
}

function WalkSessionScope({ children, owner, enabled }: {
  children: React.ReactNode;
  owner: string | null;
  enabled: boolean;
}) {
  const [selection, setSelection] = useState<string | null>(null);
  const session = useWalkSession(selection, owner, enabled);
  const { revokePet } = session;
  const revoke = useCallback((petId: string) => {
    revokePet(petId);
    if (selection === petId) setSelection(null);
  }, [selection, revokePet]);
  return <WalkSessionContext.Provider value={{ petId: selection, session, select: setSelection, revoke }}>{children}</WalkSessionContext.Provider>;
}

export function useRevokePetWalk() {
  return useContext(WalkSessionContext)?.revoke;
}

export function usePetWalkSession(petId: string, canResume: boolean) {
  const context = useContext(WalkSessionContext);
  if (!context) throw new Error("WalkSessionProvider is required");
  const { petId: selected, session, select } = context;
  const occupied = selected !== null &&
    (session.phase === "checking" || session.phase === "starting" || session.phase === "walking" || session.phase === "ending" || session.consentBusy);
  useEffect(() => {
    if (canResume && selected !== petId && !occupied) select(petId);
  }, [canResume, selected, petId, occupied, select]);
  return {
    session: selected === petId && session.phase !== "checking" ? session : null,
    completed: session.completed[petId],
    dismissResult: () => session.dismissResult(petId),
    otherPetId: occupied && selected !== petId ? selected : null,
  };
}
