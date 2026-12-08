"use client";
import { useState } from "react";
import { Sheet } from "./LocationNotice";
import sheet from "./MyLocation.module.css";
import styles from "./WalkHistory.module.css";

// 산책 기록 삭제(#967-S11). 확인 창에서 "지우기"를 눌러야 지운다. 실패하면 기록은 그대로 두고 알린다
export function WalkDeleteButton({ onDelete }: { onDelete: () => Promise<void> }) {
  const [confirming, setConfirming] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [failed, setFailed] = useState(false);
  const remove = async () => {
    setDeleting(true);
    setFailed(false);
    try {
      await onDelete();
    } catch {
      setFailed(true);
      setDeleting(false);
      setConfirming(false);
    }
  };
  return (
    <>
      <button type="button" className={styles.deleteButton} onClick={() => setConfirming(true)}>기록 삭제</button>
      {failed && <p className={styles.error} role="alert">기록을 지우지 못했어요. 잠시 뒤 다시 시도해 주세요.</p>}
      {confirming && (
        <Sheet label="산책 기록 삭제" onDismiss={() => { if (!deleting) setConfirming(false); }}>
          <h2 className={sheet.title}>이 산책 기록을 지울까요?</h2>
          <p className={sheet.body}>경로와 사진이 함께 지워지고 되돌릴 수 없어요.</p>
          <button type="button" className={`${sheet.cta} ${styles.dangerCta}`} onClick={() => void remove()} disabled={deleting} aria-busy={deleting}>
            {deleting ? "지우는 중…" : "지우기"}
          </button>
          <button type="button" className={sheet.ghost} autoFocus onClick={() => setConfirming(false)} disabled={deleting}>취소</button>
        </Sheet>
      )}
    </>
  );
}
