"use client";
import { useEffect, useId, useRef } from "react";
import { createPortal } from "react-dom";
import s from "./WalkEndConfirm.module.css";

// 산책 종료 확인 창(#1007-S15). 잘못 눌러 끝나면 되돌릴 수 없어 한 번 묻는다. 창이 떠 있는 동안에도 기록과 시간은 그대로 간다
export function WalkEndConfirm({ onContinue, onEnd }: { onContinue: () => void; onEnd: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const body = useId();
  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);
  return createPortal(
    <dialog ref={dialog} className={s.dialog} aria-labelledby={title} aria-describedby={body}
      onCancel={(event) => { event.preventDefault(); onContinue(); }}
      onClick={(event) => { if (event.target === event.currentTarget) onContinue(); }}>
      <div className={s.panel}>
        <h2 id={title}>산책 종료</h2>
        <p id={body}>산책을 마치겠어요?</p>
        <div className={s.actions}>
          <button type="button" autoFocus onClick={onContinue}>계속 산책</button>
          <button type="button" className={s.end} onClick={onEnd}>종료</button>
        </div>
      </div>
    </dialog>,
    document.body,
  );
}
