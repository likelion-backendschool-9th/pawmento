"use client";

import { useState, type ReactNode } from "react";
import type { RegisterPetInput } from "../types/ManagedPet";
import { COMPANION_KINDS } from "../types/companionKinds";
import { PetIntroductionFields } from "./PetIntroductionFields";

type Kind = (typeof COMPANION_KINDS)[number];
const serverKinds = COMPANION_KINDS.filter((kind) => kind.id === kind.species);

export function PetProfileFields({ input, change, disabled = false, birthdayCanBeEmpty = true,
  photo, demo = false, onKindChange,
}: {
  input: RegisterPetInput & { speciesDetail?: string };
  change: <K extends keyof RegisterPetInput>(key: K, value: RegisterPetInput[K]) => void;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  photo: ReactNode;
  demo?: boolean;
  onKindChange?: (kind: Kind) => void;
}) {
  const [kind, setKind] = useState<Kind["id"]>(() =>
    COMPANION_KINDS.find((option) => option.species === input.species && option.label === input.speciesDetail)?.id ?? input.species);
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  return <PetIntroductionFields name={input.name} onNameChange={(value) => change("name", value)}
    kind={kind} kindOptions={demo ? undefined : serverKinds} onKindPendingChange={() => {}}
    onKindChange={(option) => { setKind(option.id); if (onKindChange) onKindChange(option); else change("species", option.species); }}
    birthday={input.birthday} onBirthdayChange={(value) => change("birthday", value)}
    birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => {
      if (value && !birthdayCanBeEmpty) return;
      setBirthdayUnknown(value); if (value) change("birthday", "");
    }} birthdayCanBeEmpty={birthdayCanBeEmpty} disabled={disabled} photo={photo} />;
}
