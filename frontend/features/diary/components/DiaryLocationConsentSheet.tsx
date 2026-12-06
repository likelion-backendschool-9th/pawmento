"use client";
import Link from "next/link";
import { Badge, Sheet } from "@/features/map/components/LocationNotice";
import styles from "@/features/map/components/MyLocation.module.css";

// 다이어리에 위치를 붙이기 전에 받는 위치정보 이용약관 동의 시트(#678-S6).
// 산책의 WalkLocationConsentSheet와 같은 동의 API·시트 모양을 쓰고 문구만 다이어리에 맞춘다
export function DiaryLocationConsentSheet({ busy, error, onAgree, onDismiss }: {
  busy: boolean; error: string; onAgree: () => void; onDismiss: () => void;
}) {
  return (
    <Sheet label="위치정보 이용약관 동의" onDismiss={onDismiss}>
      <Badge tone="brand" variant="paw" />
      <h2 className={styles.title}>일기에 위치를 남기려면 위치정보 동의가 필요해요</h2>
      <p className={styles.body}>사진의 촬영 위치나 지도에서 고른 곳을 일기와 추억 지도에 남겨요. 위치정보 이용약관에 동의해야 위치를 붙일 수 있어요.</p>
      <p className={styles.note}>
        <Link href="/terms/location" target="_blank" rel="noopener noreferrer">위치정보 이용약관 보기(새 탭)</Link>
      </p>
      {error && <p className={styles.body} role="alert">{error}</p>}
      <button type="button" className={styles.cta} autoFocus disabled={busy} onClick={onAgree}>
        {busy ? "동의하는 중…" : "동의하고 위치 붙이기"}
      </button>
      <button type="button" className={styles.ghost} disabled={busy} onClick={onDismiss}>
        다음에 할게요
      </button>
    </Sheet>
  );
}
