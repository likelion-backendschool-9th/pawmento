"use client";

import { useState, type ReactNode } from "react";
import type { RegisterPetInput } from "../types/ManagedPet";
import { COMPANION_KINDS } from "../types/companionKinds";
import { isCalendarDate } from "@/lib/calendar";
import s from "./PetIntroduction.module.css";
import { PetIntroductionFields } from "./PetIntroductionFields";

type Kind = (typeof COMPANION_KINDS)[number];
const serverKinds = COMPANION_KINDS.filter((kind) => kind.id === kind.species);

export function PetProfileFields({ input, change, disabled = false, birthdayCanBeEmpty = true,
  photo, photoDisabled, demo = false, onKindChange, onBirthdaySelection, onPreviewChange, birthPreview, onBirthPreviewChange,
}: {
  input: RegisterPetInput & { speciesDetail?: string; birthDatePreview?: string };
  change: <K extends keyof RegisterPetInput>(key: K, value: RegisterPetInput[K]) => void;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  photo: ReactNode;
  photoDisabled?: boolean;
  demo?: boolean;
  onKindChange?: (kind: Kind) => void;
  onBirthdaySelection?: (value: string) => void;
  birthPreview?: string;
  onBirthPreviewChange?: (value: string) => void;
  onPreviewChange?: (pending: boolean) => void;
}) {
  const [kind, setKind] = useState<Kind["id"]>(() =>
    COMPANION_KINDS.find((option) => option.species === input.species && option.label === input.speciesDetail)?.id ?? input.species);
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  const [localPreview, setLocalPreview] = useState("");
  const preview = birthPreview ?? localPreview;
  function selectBirthday(value: string) {
    if (demo && onBirthdaySelection) { onBirthdaySelection(value); return; }
    const partial = Boolean(value) && !isCalendarDate(value);
    setLocalPreview(partial ? value : "");
    onBirthPreviewChange?.(partial ? value : "");
    onPreviewChange?.(partial);
    if (!partial) change("birthday", value);
  }
  return <><PetIntroductionFields name={input.name} onNameChange={(value) => change("name", value)}
    kind={kind} kindOptions={demo ? undefined : serverKinds} onKindPendingChange={() => {}}
    onKindChange={(option) => { setKind(option.id); if (onKindChange) onKindChange(option); else change("species", option.species); }}
    birthday={demo ? input.birthDatePreview ?? input.birthday : preview || input.birthday} onBirthdayChange={selectBirthday}
    birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => {
      if (value && !birthdayCanBeEmpty) return;
      setBirthdayUnknown(value); if (value) selectBirthday("");
    }} birthdayCanBeEmpty={birthdayCanBeEmpty} disabled={disabled} photo={photo} photoDisabled={photoDisabled} />
    {!demo && preview && <p className={s.previewNote} role="status">화면 미리보기예요. 선택한 연·월을 저장하는 기능은 준비 중이에요.</p>}
  </>;
}
