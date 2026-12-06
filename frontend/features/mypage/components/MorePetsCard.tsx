"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { today } from "@/lib/date";
import { NavPetPortrait } from "@/features/shell/components/NavPetPortrait";
import { useOptionalSelectedPetContext } from "@/features/pet/hooks/SelectedServerPet";
import { serverPetSpeciesName } from "@/features/pet/types/petSpecies";
import { petSpeciesName } from "@/features/shell/utils/presentation";
import { petAge } from "@/features/pet/utils/petAge";
import { birthSelectionLabel } from "@/features/pet/utils/birthDateSelection";
import type { Pet } from "@/features/pet/types/Pet";
import type { ServerPet } from "@/features/pet/types/ServerPet";
import s from "./MoreScreen.module.css";

type CardPet = {
  id: string;
  name: string;
  mode: "ACTIVE" | "GARDEN";
  photoUrl: string;
  kind: string;
  age: string | null;
  birth: string;
};
function cardPet(pet: Pet | ServerPet): CardPet {
  const server = "profilePhoto" in pet;
  return {
    id: pet.id,
    name: pet.name,
    mode: pet.mode,
    photoUrl: server ? (pet.profilePhoto?.thumbnailUrl ?? "") : pet.photoUrl,
    kind: server
      ? (serverPetSpeciesName(pet) ?? "")
      : (petSpeciesName(pet) ?? ""),
    age: server
      ? pet.ageByYear === null
        ? null
        : `${pet.ageByYear}살`
      : petAge(pet.birthday, today()),
    birth: pet.birthday
      ? pet.birthday.replaceAll("-", ".")
      : server
        ? pet.birthYear
          ? `${pet.birthYear}년생`
          : ""
        : pet.birthDatePreview
          ? birthSelectionLabel(pet.birthDatePreview)
          : "",
  };
}
export function MorePetsCard() {
  const app = useApp();
  return app.sessionSource === "http" ? (
    <ServerMorePetsCard key={`${app.account!.id}:${app.sessionGeneration}`} />
  ) : (
    <PetCards
      pets={app.state.pets.map(cardPet)}
      initialId={app.state.selectedPetId}
    />
  );
}
function ServerMorePetsCard() {
  const {
    account,
    dependencies,
    sessionGeneration,
    isHttpSessionCurrent,
    invalidateSession,
  } = useApp();
  const selection = useOptionalSelectedPetContext();
  const accountId = account!.id;
  const [snapshot, setSnapshot] = useState<{
    pets: ServerPet[] | null;
    error: string;
  }>({ pets: null, error: "" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    const current = () =>
      active && isHttpSessionCurrent(accountId, sessionGeneration);
    dependencies.accessiblePets
      .list()
      .then((pets) => {
        if (current()) setSnapshot({ pets, error: "" });
      })
      .catch((cause) => {
        if (!current()) return;
        if (
          cause instanceof ApplicationError &&
          cause.code === "UNAUTHORIZED"
        ) {
          invalidateSession();
          return;
        }
        setSnapshot({ pets: null, error: "아이들을 불러오지 못했어요." });
      });
    return () => {
      active = false;
    };
  }, [
    accountId,
    dependencies.accessiblePets,
    sessionGeneration,
    isHttpSessionCurrent,
    invalidateSession,
    attempt,
  ]);
  if (!snapshot.pets)
    return (
      <section className={s.petCard} aria-label="반려동물 관리">
        <CardHeading />
        {snapshot.error ? (
          <div className={s.cardStatus}>
            <p role="alert">{snapshot.error}</p>
            <button
              type="button"
              onClick={() => {
                setSnapshot({ pets: null, error: "" });
                setAttempt((value) => value + 1);
              }}
            >
              다시 시도
            </button>
          </div>
        ) : (
          <p role="status" className={s.cardStatus}>
            함께하는 아이들을 불러오고 있어요…
          </p>
        )}
      </section>
    );
  return (
    <PetCards
      pets={snapshot.pets.map(cardPet)}
      initialId={selection?.state.pet?.id}
    />
  );
}
function CardHeading() {
  return (
    <Link href="/pets" className={s.cardHeading}>
      <span>반려동물 관리</span>
      <Icon name="chevron" size={16} />
    </Link>
  );
}
function PetCards({
  pets,
  initialId,
}: {
  pets: CardPet[];
  initialId?: string | null;
}) {
  const [shownId, setShownId] = useState(initialId);
  const index = Math.max(
    0,
    pets.findIndex((pet) => pet.id === shownId),
  );
  const pet = pets[index];
  return (
    <section className={s.petCard} aria-label="반려동물 관리">
      <CardHeading />
      {pet ? (
        <>
          <div className={s.petContent} aria-live="polite" aria-atomic="true">
            <NavPetPortrait pet={pet} className={s.petPortrait} />
            <div className={s.petInfo}>
              <h2>{pet.name}</h2>
              <p className={s.petFacts}>
                {[pet.kind, pet.age].filter(Boolean).join(" · ")}
              </p>
              {pet.birth && (
                <p className={s.petBirth}>
                  <Icon name="calendar" size={13} />
                  {pet.birth}
                </p>
              )}
              <span className={s.petMode}>
                {pet.mode === "GARDEN" ? "기억의 정원" : "함께하는 일상"}
              </span>
            </div>
          </div>
          {pets.length > 1 && (
            <div
              className={s.petControls}
              role="group"
              aria-label="다른 반려동물 보기"
            >
              <span className={s.petPosition}>
                {index + 1}
                <span> / {pets.length}</span>
              </span>
              <div>
                <button
                  type="button"
                  aria-label="이전 반려동물 보기"
                  disabled={index === 0}
                  onClick={() => setShownId(pets[index - 1].id)}
                >
                  <span className={s.previous}>
                    <Icon name="chevron" size={18} />
                  </span>
                </button>
                <button
                  type="button"
                  aria-label="다음 반려동물 보기"
                  disabled={index === pets.length - 1}
                  onClick={() => setShownId(pets[index + 1].id)}
                >
                  <Icon name="chevron" size={18} />
                </button>
              </div>
            </div>
          )}
        </>
      ) : (
        <div className={s.cardStatus}>
          <p>함께할 아이의 프로필을 등록해 주세요.</p>
          <Link href="/pets">반려동물 등록·관리</Link>
        </div>
      )}
    </section>
  );
}
