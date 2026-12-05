"use client";

import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useWalkSession } from "./useWalkSession";

type WalkPet = { id: string; name: string };
type MapView = { petId: string; outing: boolean; openOuting: () => void };

type Session = ReturnType<typeof useWalkSession>;
const WalkSessionContext = createContext<{
  pet: WalkPet | null;
  session: Session;
  select: (pet: WalkPet) => void;
  revoke: (petId: string) => void;
  mapView: MapView | null;
  setMapView: (view: MapView | null) => void;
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
  const [mapView, setMapView] = useState<MapView | null>(null);
  const [selection, setSelection] = useState<WalkPet | null>(null);
  const petId = selection?.id ?? null;
  const session = useWalkSession(petId, owner, enabled);
  const { revokePet } = session;
  const revoke = useCallback((petId: string) => {
    revokePet(petId);
    setSelection((selected) => selected?.id === petId ? null : selected);
  }, [revokePet]);
  return <WalkSessionContext.Provider value={{ pet: selection, session, select: setSelection, revoke, mapView, setMapView }}>{children}</WalkSessionContext.Provider>;
}

export function useRevokePetWalk() {
  return useContext(WalkSessionContext)?.revoke;
}

export function useWalkMapView(petId: string, outing: boolean, openOuting: () => void) {
  const setMapView = useContext(WalkSessionContext)?.setMapView;
  useEffect(() => {
    if (!setMapView) return;
    setMapView({ petId, outing, openOuting });
    return () => setMapView(null);
  }, [petId, outing, openOuting, setMapView]);
}

export function useActiveWalk() {
  const context = useContext(WalkSessionContext);
  if (!context?.pet) return null;
  const { pet, session, mapView } = context;
  const outingVisible = mapView ? mapView.petId === pet.id && mapView.outing : undefined;
  return {
    pet, outingVisible, phase: session.phase, closed: session.closed, points: session.points, seconds: session.seconds,
    openOuting: mapView?.petId === pet.id ? mapView.openOuting : undefined,
  };
}

export function usePetWalkSession(petId: string, petName: string, canResume: boolean) {
  const context = useContext(WalkSessionContext);
  if (!context) throw new Error("WalkSessionProvider is required");
  const { pet, session, select } = context;
  const selected = pet?.id ?? null;
  const occupied = selected !== null &&
    (session.phase === "checking" || session.phase === "starting" || session.phase === "walking" || session.phase === "ending" || session.consentBusy);
  useEffect(() => {
    if (!canResume) return;
    if (selected === petId ? pet?.name !== petName : !occupied) select({ id: petId, name: petName });
  }, [canResume, selected, pet?.name, petId, petName, occupied, select]);
  return {
    session: selected === petId && session.phase !== "checking" ? session : null,
    completed: session.completed[petId],
    dismissResult: () => session.dismissResult(petId),
    otherPetId: occupied && selected !== petId ? selected : null,
  };
}
