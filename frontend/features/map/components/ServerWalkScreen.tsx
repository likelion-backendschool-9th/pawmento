"use client";

import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import { useConfirmedMapPet } from "../hooks/useConfirmedMapPet";
import type { serverWalkMapRoute } from "../utils/serverWalkMapRoute";
import { MapScreen } from "./MapScreen";

export function ServerWalkScreen({ route }: { route: NonNullable<ReturnType<typeof serverWalkMapRoute>> }) {
  const { petId, view, date } = route;
  const { pet, ready, rechecking } = useConfirmedMapPet(petId);
  if (!pet) return <ServerPetStatus />;
  return (
    <>
      {!ready && !rechecking && <ServerPetStatus />}
      <div inert={!ready}>
        <MapScreen pet={pet} server ready={ready} initialView={view} initialDate={date} canOpenDiary={() => false} />
      </div>
    </>
  );
}
