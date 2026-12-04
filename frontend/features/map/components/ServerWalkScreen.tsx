"use client";

import { useLayoutEffect, useState } from "react";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import type { serverWalkMapRoute } from "../utils/serverWalkMapRoute";
import { MapScreen } from "./MapScreen";

export function ServerWalkScreen({ route }: { route: NonNullable<ReturnType<typeof serverWalkMapRoute>> }) {
  const { petId, view, date } = route;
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

  const pet = ready ? state.pet : confirmed;
  if (!pet) return <ServerPetStatus />;
  return (
    <>
      {!ready && <ServerPetStatus />}
      <div inert={!ready}>
        <MapScreen pet={pet} server ready={ready} initialView={view} initialDate={date} canOpenDiary={() => false} />
      </div>
    </>
  );
}
