"use client";
import Link from "next/link";
import { Badge, Sheet } from "./LocationNotice";
import styles from "./MyLocation.module.css";

// 산책 길을 기록하기 전에 받는 위치정보 이용약관 동의 시트 (#506-S15, 작업 순서 8-2).
// 계정이 동의가 필요하거나 서버가 403 LOCATION_CONSENT_REQUIRED를 주면 띄운다. "내 위치" 안내와 같은 시트를 쓴다
export function WalkLocationConsentSheet({
  walking,
  busy,
  error,
  onAgree,
  onDismiss,
}: {
  walking: boolean;
  busy: boolean;
  error: string;
  onAgree: () => void;
  onDismiss: () => void;
}) {
  return (
    <Sheet label="위치정보 이용약관 동의" onDismiss={onDismiss}>
      <Badge tone="brand" variant="paw" />
      <h2 className={styles.title}>산책 길을 남기려면 위치정보 동의가 필요해요</h2>
      <p className={styles.body}>산책하는 동안 위치를 모아 지도에 함께 걸은 길을 그려요. 위치정보 이용약관에 동의해야 기록할 수 있어요.</p>
      <p className={styles.note}>
        <Link href="/terms/location" target="_blank" rel="noopener noreferrer">위치정보 이용약관 보기(새 탭)</Link>
      </p>
      {error && <p className={styles.body} role="alert">{error}</p>}
      <button type="button" className={styles.cta} autoFocus disabled={busy} onClick={onAgree}>
        {busy ? "동의하는 중…" : walking ? "동의하고 계속 기록하기" : "동의하고 산책 시작"}
      </button>
      <button type="button" className={styles.ghost} disabled={busy} onClick={onDismiss}>
        다음에 할게요
      </button>
    </Sheet>
  );
}
