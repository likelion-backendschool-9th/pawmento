"use client";
import { useEffect, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { canStepPhoto, stepPhoto, swipeDelta } from "../utils/photoViewer";
import styles from "./WalkPhotoViewer.module.css";

// 산책 중 남긴 사진을 화면 전체로 본다(#967-S6). 이전·다음 버튼이나 옆으로 넘겨 바꾸고,
// 닫기 버튼·바깥 영역·Esc로 닫는다. 브라우저의 모달 dialog라 열려 있는 동안 Tab 이동이 안에서만 돈다
export function WalkPhotoViewer({
  photos,
  initialIndex,
  onClose,
}: {
  photos: readonly string[];
  initialIndex: number;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [index, setIndex] = useState(initialIndex);
  const swipeStart = useRef<number | null>(null);
  const count = photos.length;
  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal();
    return () => {
      if (element?.open) element.close();
    };
  }, []);
  const step = (delta: -1 | 1) => setIndex((current) => stepPhoto(current, delta, count));
  return (
    <dialog
      ref={dialog}
      className={styles.viewer}
      aria-label={`산책 사진 ${index + 1} / ${count}`}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onClick={(event) => {
        // 사진 밖의 어두운 영역을 누르면 닫는다
        if (event.target === event.currentTarget) onClose();
      }}
      onKeyDown={(event) => {
        if (event.key === "ArrowLeft") step(-1);
        if (event.key === "ArrowRight") step(1);
      }}
    >
      <div className={styles.bar}>
        <span className={styles.count} aria-live="polite">{index + 1} / {count}</span>
        <button type="button" className={styles.close} onClick={onClose} aria-label="사진 닫기" autoFocus>
          <Icon name="close" size={22} />
        </button>
      </div>
      <div
        className={styles.frame}
        onClick={(event) => {
          if (event.target === event.currentTarget) onClose();
        }}
        onPointerDown={(event) => { swipeStart.current = event.clientX; }}
        onPointerUp={(event) => {
          if (swipeStart.current === null) return;
          const delta = swipeDelta(swipeStart.current, event.clientX);
          swipeStart.current = null;
          if (delta !== 0) step(delta);
        }}
      >
        {/* eslint-disable-next-line @next/next/no-img-element -- 사진은 서버에서 받은 데이터 URL이다 */}
        <img src={photos[index]} alt={`산책 중 남긴 사진 ${index + 1}`} draggable={false} />
      </div>
      {count > 1 && (
        <div className={styles.nav}>
          <button type="button" onClick={() => step(-1)} disabled={!canStepPhoto(index, -1, count)} aria-label="이전 사진">
            <Icon name="chevron" size={22} />
          </button>
          <button type="button" onClick={() => step(1)} disabled={!canStepPhoto(index, 1, count)} aria-label="다음 사진">
            <Icon name="chevron" size={22} />
          </button>
        </div>
      )}
    </dialog>
  );
}
