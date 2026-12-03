"use client";

import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetSelectButton } from "../../pet/components/ServerPetSelectButton";
import Link from "next/link";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { lifeStyles as s } from "../../shell/components/LifeUi";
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
    <section className={s.panel}>
      <div className={s.panelHeading}>
        <h2>가족으로 함께하는 친구</h2>
        <span className="badge">{pets.length}</span>
      </div>
      {pets.map((pet) => (
        <div className={s.memberRow} key={pet.id}>
          <span className={s.avatar}>{pet.name.slice(0, 1)}</span>
          <div>
            <strong>{pet.name}</strong>
            <small>#{pet.tag} · {serverPetSpeciesName(pet)} · {pet.mode === "GARDEN" ? "기억의 정원" : "일상"}</small>
          </div>
          <div>
            <Link className="text-link" href={`/pets/manage/${encodeURIComponent(pet.id)}/family`}>가족 보기</Link>
            <ServerPetSelectButton petId={pet.id} />
          </div>
        </div>
      ))}
    </section>
  );
}
