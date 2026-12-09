"use client";

import { useId, type ReactNode } from "react";
import s from "./PetManagementList.module.css";

type Mode = "ACTIVE" | "GARDEN";
const modes: Mode[] = ["ACTIVE", "GARDEN"];
export function PetManagementTabs({ value, onChange, children }: {
  value: Mode; onChange: (mode: Mode) => void; children: ReactNode;
}) {
  const id = useId();
  return <>
    <div className={s.tabs} role="tablist" aria-label="반려동물 모드">
      {modes.map((mode, index) => <button key={mode} type="button" role="tab"
        id={`${id}-${mode}`} aria-selected={value === mode} aria-controls={`${id}-panel`}
        tabIndex={value === mode ? 0 : -1}
        onClick={() => onChange(mode)}
        onKeyDown={(event) => {
          if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
          event.preventDefault();
          const next = event.key === "Home" ? 0 : event.key === "End" ? 1 : 1 - index;
          onChange(modes[next]);
          document.getElementById(`${id}-${modes[next]}`)?.focus();
        }}>
        {mode === "ACTIVE" ? "일상" : "정원"}
      </button>)}
    </div>
    <div role="tabpanel" id={`${id}-panel`} aria-labelledby={`${id}-${value}`} tabIndex={0}>
      {children}
    </div>
  </>;
}
export function EmptyPetMode({ mode }: { mode: Mode }) {
  const garden = mode === "GARDEN";
  return <div className={s.emptyMode}>
    <strong>{garden ? "정원" : "일상"} 모드의 아이가 아직 없어요.</strong>
    <p>{garden
      ? "기억의 정원은 그리운 아이와 함께했던 추억을 간직하고 돌아보는 공간이에요."
      : "함께하는 일상은 아이와 보내는 오늘을 사진과 일기로 남기는 공간이에요."}</p>
  </div>;
}
