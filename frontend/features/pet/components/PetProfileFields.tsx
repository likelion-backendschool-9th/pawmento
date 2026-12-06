"use client";

import { useState, type ReactNode } from "react";
import type { PetKindField } from "../utils/petKindInput";
import { PetIntroductionFields } from "./PetIntroductionFields";

export function PetProfileFields({ input, change, disabled = false, birthdayCanBeEmpty = true,
  photo, photoDisabled, demo = false, kindField, legacyKindLabel, onBirthdaySelection, birthdayError, largePhoto = false,
}: {
  input: {
    name: string;
    birthday: string;
    birthDatePreview?: string;
  };
  change: (key: "name" | "birthday", value: string) => void;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  photo: ReactNode;
  photoDisabled?: boolean;
  largePhoto?: boolean;
  demo?: boolean;
  kindField: PetKindField;
  legacyKindLabel?: string;
  onBirthdaySelection?: (value: string) => void;
  birthdayError?: string;
}) {
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  function selectBirthday(value: string) {
    if (demo && onBirthdaySelection) onBirthdaySelection(value);
    else change("birthday", value);
  }
  return <PetIntroductionFields name={input.name} onNameChange={(value) => change("name", value)}
    kindField={kindField} legacyKindLabel={legacyKindLabel}
    birthday={demo ? input.birthDatePreview ?? input.birthday : input.birthday} onBirthdayChange={selectBirthday}
    birthdayError={birthdayError}
    birthdayHint={!demo && !birthdayCanBeEmpty ? "새 출생 정보를 선택하지 않으면 저장된 값이 유지돼요." : undefined}
    birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => {
      if (value && !birthdayCanBeEmpty) return;
      setBirthdayUnknown(value); if (value) selectBirthday("");
    }} birthdayCanBeEmpty={birthdayCanBeEmpty} disabled={disabled} largePhoto={largePhoto} photo={photo} photoDisabled={photoDisabled} />;
}
