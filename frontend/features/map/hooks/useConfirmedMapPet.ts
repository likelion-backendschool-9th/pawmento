"use client";

import { useLayoutEffect, useState } from "react";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";

export function useConfirmedMapPet(petId: string) {
  const { state, getSnapshot, subscribe, subscribeAccess } = useSelectedPetContext();
  const ready = state.status === "ready" && state.pet?.id === petId;
  const [confirmed, setConfirmed] = useState(() => ready ? state.pet : null);
  useLayoutEffect(() => {
    const update = () => {
      const next = getSnapshot();
      if (next.status === "ready" && next.pet?.id === petId) setConfirmed(next.pet);
      else if (next.status === "forbidden" || next.status === "missing" ||
        next.status === "session-lost" || (next.requestedId && next.requestedId !== petId)) setConfirmed(null);
    };
    const stop = subscribe(update);
    const stopAccess = subscribeAccess((event, id) => {
      if (event === "session-lost" || (event === "pet-access-lost" && id === petId)) setConfirmed(null);
    });
    update();
    return () => { stop(); stopAccess(); };
  }, [getSnapshot, subscribe, subscribeAccess, petId]);

  return { pet: ready ? state.pet : confirmed, ready };
}
