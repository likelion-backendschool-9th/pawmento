"use client";

import { useLayoutEffect } from "react";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useRevokePetWalk } from "./WalkSessionProvider";

export function WalkPetAccessBoundary() {
  const { subscribeAccess, state } = useSelectedPetContext();
  const revoke = useRevokePetWalk();
  useLayoutEffect(() => subscribeAccess((event, petId) => {
    if (event === "pet-access-lost" && petId) revoke?.(petId);
  }), [subscribeAccess, revoke]);
  useLayoutEffect(() => {
    if (state.status === "missing" && state.requestedId) revoke?.(state.requestedId);
  }, [state.status, state.requestedId, revoke]);
  return null;
}
