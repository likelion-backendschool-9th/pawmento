"use client";

import { useId, type ReactNode } from "react";
import { BirthdayDateField } from "./BirthdayDateField";
import { PetKindCombobox } from "./PetKindCombobox";
import { COMPANION_KINDS } from "../types/companionKinds";
import s from "./PetIntroduction.module.css";

type Kind = (typeof COMPANION_KINDS)[number];

const introductionCopy = {
  onboarding: { title: "우리 아이를 소개해 주세요", description: "이름과 사진으로 첫 기억을 시작해요." },
  create: { title: "새로운 친구를 소개해 주세요", description: "함께할 아이의 이름과 사진을 차근차근 담아 주세요." },
  edit: { title: "우리 아이의 프로필을 다듬어요", description: "이름부터 생일까지, 달라진 정보를 편하게 바꿔 주세요." },
};

export function PetIntroductionHeading({ variant = "onboarding" }: { variant?: keyof typeof introductionCopy }) {
  const content = introductionCopy[variant];
  return <header className={s.heading}>
    <h1>{content.title}</h1>
    <p>{content.description}</p>
  </header>;
}

export function PetIntroductionFields({
  name, onNameChange, kind, onKindChange, onKindPendingChange, birthday,
  onBirthdayChange, birthdayUnknown, onBirthdayUnknownChange, photo,
  birthdayCanBeEmpty = true, disabled = false, photoDisabled = disabled, kindOptions, readOnlyKindName, birthdayError, birthdayHint,
}: {
  name: string;
  onNameChange: (value: string) => void;
  kind: Kind["id"] | null;
  onKindChange: (kind: Kind) => void;
  onKindPendingChange: (pending: boolean) => void;
  birthday: string;
  onBirthdayChange: (value: string) => void;
  birthdayUnknown: boolean;
  onBirthdayUnknownChange: (value: boolean) => void;
  photo: ReactNode;
  photoDisabled?: boolean;
  birthdayCanBeEmpty?: boolean;
  birthdayError?: string;
  birthdayHint?: string;
  disabled?: boolean;
  kindOptions?: readonly Kind[];
  readOnlyKindName?: string;
}) {
  const birthdayLabel = useId();
  const birthdayMessage = useId();
  return <div className={s.fields}>
    <fieldset className={s.photo} disabled={photoDisabled}>{photo}</fieldset>
    <fieldset className={s.fields} disabled={disabled}>
      <label>이름<input value={name} onChange={(event) => onNameChange(event.target.value)} placeholder="아이의 이름을 알려주세요" maxLength={20} required /></label>
      {readOnlyKindName !== undefined
        ? <label>종류<input value={readOnlyKindName} readOnly /></label>
        : <PetKindCombobox value={kind} options={kindOptions} onChange={onKindChange} onPendingChange={onKindPendingChange} />}
      <div className={s.field}>
        <span className={s.fieldLabel} id={birthdayLabel}>출생 정보</span>
        <div className={s.birthdayChoices} role="group" aria-labelledby={birthdayLabel}>
          <button type="button" aria-pressed={!birthdayUnknown} onClick={() => onBirthdayUnknownChange(false)}>알고 있는 만큼 선택</button>
          <button type="button" aria-pressed={birthdayUnknown} disabled={!birthdayCanBeEmpty} onClick={() => onBirthdayUnknownChange(true)}>나중에 알려줄게요</button>
        </div>
        {!birthdayUnknown && <BirthdayDateField allowPartial value={birthday} onChange={onBirthdayChange}
          describedBy={birthdayError || birthdayHint ? birthdayMessage : undefined} />}
        {birthdayError
          ? <p id={birthdayMessage} className="error" role="alert">{birthdayError}</p>
          : birthdayHint && <p id={birthdayMessage} className={s.previewNote}>{birthdayHint}</p>}
      </div>
    </fieldset>
  </div>;
}
