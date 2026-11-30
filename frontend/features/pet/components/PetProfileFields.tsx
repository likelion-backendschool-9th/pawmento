"use client";

import { useId, useState } from "react";
import { Icon } from "@/components/Icon";
import { speciesName } from "../../shell/utils/presentation";
import type { RegisterPetInput } from "../types/ManagedPet";
import { BirthdayDateField } from "./BirthdayDateField";
import s from "./PetProfileForm.module.css";

export function PetProfileFields({
  input,
  change,
  breedMaxLength,
  disabled = false,
  birthdayCanBeEmpty = true,
}: {
  input: RegisterPetInput;
  change: <K extends keyof RegisterPetInput>(key: K, value: RegisterPetInput[K]) => void;
  breedMaxLength: number;
  disabled?: boolean;
  birthdayCanBeEmpty?: boolean;
}) {
  const birthdayLabel = useId();
  const breeds = useId();
  const speciesId = useId();
  const [choosingBirthday, setChoosingBirthday] = useState(Boolean(input.birthday));
  const showBirthday = choosingBirthday || Boolean(input.birthday) || !birthdayCanBeEmpty;
  return (
    <fieldset className={s.controls} disabled={disabled}>
      <label>
        <span className={s.label}>이름 <small>필수</small></span>
        <input value={input.name} onChange={(event) => change("name", event.target.value)}
          placeholder="아이의 이름을 알려주세요" maxLength={20} required />
      </label>
      <div className={s.field}>
        <label htmlFor={speciesId}>어떤 친구인가요?</label>
        <span className={s.select}>
          <select id={speciesId} value={input.species}
            onChange={(event) => change("species", event.target.value as RegisterPetInput["species"])}>
            {Object.entries(speciesName).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
          </select>
          <Icon name="chevron" size={17} />
        </span>
      </div>
      <div className={s.field}>
        <span id={birthdayLabel}>생일</span>
        {birthdayCanBeEmpty && <div className={s.birthdayChoices} role="group" aria-labelledby={birthdayLabel}>
          <button type="button" aria-pressed={showBirthday} onClick={() => setChoosingBirthday(true)}>생일 선택</button>
          <button type="button" aria-pressed={!showBirthday} onClick={() => { setChoosingBirthday(false); change("birthday", ""); }}>나중에 알려줄게요</button>
        </div>}
        {showBirthday && <BirthdayDateField value={input.birthday} onChange={(value) => change("birthday", value)} />}
      </div>
      <details className={s.additional}>
        <summary>추가 정보 · 품종</summary>
        <label>
          <span className={s.label}>품종 <small>선택</small></span>
          <input list={breeds} value={input.breed} maxLength={breedMaxLength}
            onChange={(event) => change("breed", event.target.value)} placeholder="찾거나 직접 입력해 주세요" />
          <datalist id={breeds}>
            {(input.species === "DOG" ? ["웰시코기", "말티즈", "푸들", "포메라니안", "골든리트리버", "믹스"]
              : input.species === "CAT" ? ["코리안숏헤어", "러시안블루", "랙돌", "페르시안", "믹스"] : [])
              .map((breed) => <option key={breed} value={breed} />)}
          </datalist>
        </label>
      </details>
    </fieldset>
  );
}
