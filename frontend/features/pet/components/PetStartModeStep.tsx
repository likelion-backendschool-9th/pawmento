"use client";

import type { FormEvent, ReactNode } from "react";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import type { Pet } from "../types/Pet";
import s from "./PetStartModeStep.module.css";

type StartMode = Pet["mode"];

const options = [
  { value: "ACTIVE", title: "일상", caption: "함께하는 오늘을 기록해요" },
  { value: "GARDEN", title: "기억의 정원", caption: "그리운 아이의 추억을 간직해요" },
] as const;

// 첫 등록의 시작 공간 선택(#888-R2). 마크업과 문구는 데모 첫 등록의 모드 선택(OnboardingScreen)과 같다.
// member 파일을 가져다 쓰지 않으려고 pet에 옮겨 두었다. 앱 본문에 이미 main이 있어 바깥은 div다
export function PetStartModeStep({ mode, onModeChange, locked, busy, error, submitLabel, onSubmit }: {
  mode: StartMode | null;
  onModeChange: (mode: StartMode) => void;
  /** 등록 결과를 확인하지 못했을 때처럼 처음 고른 모드로만 다시 보내야 하면 카드를 고를 수 없다 */
  locked: boolean;
  busy: boolean;
  error: ReactNode;
  submitLabel?: string;
  onSubmit: () => void;
}) {
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!busy && mode) onSubmit();
  }

  // 실제 등록 화면은 앱 헤더와 본문 여백 안에 있다. 데모처럼 화면 전체로 보이도록 그 위를 덮는다
  return <div className={s.overlay}><div className={s.screen} data-step="mode">
    <div className={s.brand}><Brand /></div>
    <section className={s.content}>
      <header className={s.heading}>
        <h1>어떤 공간에서 시작할까요?</h1>
        <p>함께하는 오늘도, 오래 간직할 기억도 소중하니까요.</p>
      </header>
      <form onSubmit={submit} className={s.form}>
        <fieldset disabled={busy}>
          <div className={s.modeChoices} role="radiogroup" aria-label="시작할 공간">
            {options.map((option) => <label key={option.value} className={s.modeChoice} data-mode={option.value}>
              <input type="radio" name="mode" value={option.value} checked={mode === option.value} disabled={locked} onChange={() => onModeChange(option.value)} required />
              <span className={s.modeArt} aria-hidden="true" /><span className={s.modeCheck} aria-hidden="true">{mode === option.value && <Icon name="check" size={14} />}</span>
              <span><strong>{option.title}</strong><small>{option.caption}</small></span>
            </label>)}
          </div>
          <p className={s.modeNote}>선택한 공간은 나중에 반려동물 관리에서 바꿀 수 있어요.</p>
          {error && <p className={s.error} role="alert">{error}</p>}
          <button className={s.primary} type="submit" disabled={busy || !mode}>{busy ? "기록 공간을 여는 중…" : submitLabel ?? "이 공간에서 시작하기"}<Icon name="arrow" size={18} /></button>
        </fieldset>
      </form>
    </section>
  </div></div>;
}
