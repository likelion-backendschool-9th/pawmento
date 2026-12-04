"use client";
import { useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import s from "./HomeProfileControl.module.css";

// 이 기기의 UI 안내 확인 여부만 보관한다. 반려동물 선택은 저장하지 않는다.
export function HomeProfileGuide({ active, petId }: { active: boolean; petId?: string }) {
  const app = useApp();
  const { dependencies, sessionSource, sessionGeneration, isHttpSessionCurrent } = app;
  const accountId = app.account?.id;
  const demoPets = app.state.pets;
  const dialog = useRef<HTMLDialogElement>(null);
  const [visible, setVisible] = useState(false);
  const key = `pawmento.ui.pet-switch-guide.v1:${accountId}`;
  useEffect(() => {
    if (!active || !accountId || !petId) return;
    let cancelled = false;
    async function prepare() {
      try { if (localStorage.getItem(key) === "seen") return; } catch { /* 저장 제한 시에도 안내는 제공한다. */ }
      try {
        const pets = sessionSource === "http" ? await dependencies.accessiblePets.list() : demoPets;
        if (cancelled || (sessionSource === "http" && !isHttpSessionCurrent(accountId!, sessionGeneration))) return;
        if (pets.some(item => item.id !== petId)) setVisible(true);
      } catch { /* 안내를 위한 조회 실패는 기존 홈 사용을 막지 않는다. */ }
    }
    void prepare();
    return () => { cancelled = true; };
  }, [active, accountId, petId, key, sessionSource, sessionGeneration, dependencies, demoPets, isHttpSessionCurrent]);
  useEffect(() => {
    if (visible && active) dialog.current?.showModal();
    else dialog.current?.close();
  }, [visible, active]);
  function dismiss() {
    try { localStorage.setItem(key, "seen"); } catch { /* 현재 화면에서는 닫는다. */ }
    dialog.current?.close(); setVisible(false);
  }
  return <dialog ref={dialog} className={s.guideOverlay} aria-label="반려동물 전환 안내"
    onCancel={event => { event.preventDefault(); dismiss(); }}>
    <button type="button" className={s.guideDismiss} aria-label="안내 닫기" onClick={dismiss}>
      <span className={s.guideBubble}>길게 눌러 다른 아이로 바꿔보세요</span>
    </button>
  </dialog>;
}
