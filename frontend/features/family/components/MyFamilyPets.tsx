"use client";

import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetSelectButton } from "../../pet/components/ServerPetSelectButton";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { PetManagementCard } from "../../pet/components/PetManagementCard";
import s from "../../pet/components/PetManagementList.module.css";
import { messageOf } from "../../shell/utils/presentation";
import type { ServerPet } from "../../pet/types/ServerPet";
import { serverPetSpeciesName } from "../../pet/types/petSpecies";
import { ApplicationError } from "@/lib/application/ApplicationError";

export function MyFamilyPets() {
  const { dependencies } = useApp();
  const { expire } = useSelectedPetContext();
  const [pets, setPets] = useState<ServerPet[] | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    dependencies.accessiblePets.list().then(
      (result) => { if (active) setPets(result.filter((pet) => pet.accessRole === "FAMILY")); },
      (cause) => {
        if (!active) return;
        if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") expire();
        else setError(messageOf(cause));
      },
    );
    return () => { active = false; };
  }, [dependencies, expire, attempt]);

  if (error) return <div className="error" role="alert">{error}
    <button type="button" className="text-link" onClick={() => { setError(""); setPets(null); setAttempt((value) => value + 1); }}>다시 시도</button>
  </div>;
  if (pets === null) return <p className="loading-bar" role="status">함께하는 가족을 확인하고 있어요…</p>;
  if (!pets?.length) return null;
  return (
    <div className={s.cards}>
      {pets.map((pet) => {
        const familyHref = `/pets/manage/${encodeURIComponent(pet.id)}/family`;
        return <PetManagementCard key={pet.id} name={pet.name}
          photo={pet.profilePhoto?.thumbnailUrl} kind={serverPetSpeciesName(pet) ?? ""}
          mode={pet.mode} role="FAMILY"
          birth={pet.birthday?.replaceAll("-", ".") ?? (pet.birthYear ? `${pet.birthYear}년생` : "생일 미등록")}
          profileHref={familyHref} familyHref={familyHref}>
          <ServerPetSelectButton petId={pet.id} />
        </PetManagementCard>;
      })}
    </div>
  );
}
