"use client";

import { useState, type ReactNode } from "react";
import type { PetKindChoice, PetKindValue } from "../types/petSpecies";
import { PetIntroductionFields } from "./PetIntroductionFields";

export function PetProfileFields({ input, change, disabled = false, birthdayCanBeEmpty = true,
  photo, photoDisabled, demo = false, onKindChange, onKindPendingChange, onBirthdaySelection, birthdayError,
}: {
  input: Omit<PetKindValue, "species"> & {
    species: PetKindValue["species"] | null;
    name: string;
    birthday: string;
    birthDatePreview?: string;
  };
  change: (key: "name" | "birthday", value: string) => void;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  photo: ReactNode;
  photoDisabled?: boolean;
  demo?: boolean;
  onKindChange: (kind: PetKindChoice) => void;
  onKindPendingChange: (pending: boolean) => void;
  onBirthdaySelection?: (value: string) => void;
  birthdayError?: string;
}) {
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  function selectBirthday(value: string) {
    if (demo && onBirthdaySelection) onBirthdaySelection(value);
    else change("birthday", value);
  }
  const kind = input.species === null ? null : { ...input, species: input.species };
  return <PetIntroductionFields name={input.name} onNameChange={(value) => change("name", value)}
    kind={kind} onKindPendingChange={onKindPendingChange} onKindChange={onKindChange}
    birthday={demo ? input.birthDatePreview ?? input.birthday : input.birthday} onBirthdayChange={selectBirthday}
    birthdayError={birthdayError}
    birthdayHint={!demo && !birthdayCanBeEmpty ? "새 출생 정보를 선택하지 않으면 저장된 값이 유지돼요." : undefined}
    birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => {
      if (value && !birthdayCanBeEmpty) return;
      setBirthdayUnknown(value); if (value) selectBirthday("");
    }} birthdayCanBeEmpty={birthdayCanBeEmpty} disabled={disabled} photo={photo} photoDisabled={photoDisabled} />;
}
