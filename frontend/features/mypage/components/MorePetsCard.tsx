"use client";

import Link from "next/link";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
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
// 더보기에서 지금 기록 중인 아이. 서버 세션은 선택한 서버 아이, 데모는 선택한 데모 아이다
export function useMoreSelectedPet(): Pet | ServerPet | undefined {
  const app = useApp();
  const selection = useOptionalSelectedPetContext();
  return app.sessionSource === "http"
    ? (selection?.state.pet ?? undefined)
    : app.state.pets.find((pet) => pet.id === app.state.selectedPetId);
}
export function MorePetsCard() {
  const app = useApp();
  const selected = useMoreSelectedPet();
  const pet = selected ? cardPet(selected) : null;
  return (
    <section className={s.petCard} aria-label="현재 반려동물 관리">
      {pet ? (
        <>
          <Link href="/pets" className={s.petContent} aria-label={`${pet.name} 반려동물 관리`}>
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
            <Icon name="chevron" size={20} />
          </Link>
          <Link
            className={s.familyLink}
            href={
              app.sessionSource === "http"
                ? `/pets/manage/${pet.id}/family`
                : `/pets/${pet.id}/family`
            }
          >
            <Icon name="users" size={18} />
            <span>함께 기록하는 가족</span>
            <Icon name="chevron" size={16} />
          </Link>
        </>
      ) : (
        <Link href="/pets" className={s.cardStatus}>
          <span>함께하는 아이를 확인해 주세요.</span>
          <Icon name="chevron" size={20} />
        </Link>
      )}
    </section>
  );
}
