"use client";

import { useState, type ReactNode } from "react";
import type { EditPetProfileInput, RegisterPetInput } from "../types/ManagedPet";
import { isLegacyPetSpecies, serverPetSpeciesName } from "../types/petSpecies";
import { COMPANION_KINDS } from "../types/companionKinds";
import { PetIntroductionFields } from "./PetIntroductionFields";

type Kind = (typeof COMPANION_KINDS)[number];
const serverKinds = COMPANION_KINDS.filter((kind) => kind.id === kind.species);

export function PetProfileFields({ input, change, disabled = false, birthdayCanBeEmpty = true,
  photo, photoDisabled, demo = false, onKindChange, onBirthdaySelection, birthdayError,
}: {
  input: EditPetProfileInput & { speciesDetail?: string; birthDatePreview?: string };
  change: <K extends keyof RegisterPetInput>(key: K, value: RegisterPetInput[K]) => void;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  photo: ReactNode;
  photoDisabled?: boolean;
  demo?: boolean;
  onKindChange?: (kind: Kind) => void;
  onBirthdaySelection?: (value: string) => void;
  birthdayError?: string;
}) {
  const legacySpecies = isLegacyPetSpecies(input.species) ? input.species : null;
  const [kind, setKind] = useState<Kind["id"] | null>(() =>
    COMPANION_KINDS.find((option) => option.species === input.species && option.label === input.speciesDetail)?.id ?? legacySpecies);
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  function selectBirthday(value: string) {
    if (demo && onBirthdaySelection) onBirthdaySelection(value);
    else change("birthday", value);
  }
  return <PetIntroductionFields name={input.name} onNameChange={(value) => change("name", value)}
    kind={kind} kindOptions={demo ? undefined : serverKinds}
    readOnlyKindName={legacySpecies === null ? serverPetSpeciesName(input) : undefined} onKindPendingChange={() => {}}
    onKindChange={(option) => { setKind(option.id); if (onKindChange) onKindChange(option); else change("species", option.species); }}
    birthday={demo ? input.birthDatePreview ?? input.birthday : input.birthday} onBirthdayChange={selectBirthday}
    birthdayError={birthdayError}
    birthdayHint={!demo && !birthdayCanBeEmpty ? "새 출생 정보를 선택하지 않으면 저장된 값이 유지돼요." : undefined}
    birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => {
      if (value && !birthdayCanBeEmpty) return;
      setBirthdayUnknown(value); if (value) selectBirthday("");
    }} birthdayCanBeEmpty={birthdayCanBeEmpty} disabled={disabled} photo={photo} photoDisabled={photoDisabled} />;
}
