"use client";
import { useRef, useState } from "react";
import { formatClock } from "../utils/walkRecord";
import { WalkPhotoViewer } from "./WalkPhotoViewer";
import { activityIconPaths, activityLabels, type WalkActivity } from "../utils/walkActivities";
import styles from "./WalkActivitySummary.module.css";

type Props = { activities: readonly WalkActivity[] };

export function WalkActivitySummary({ activities }: Props) {
  // 크게 보고 있는 사진의 순서. 닫으면 눌렀던 썸네일로 초점을 돌린다(#967-S6)
  const [viewing, setViewing] = useState<number | null>(null);
  const thumbnails = useRef<Array<HTMLButtonElement | null>>([]);
  if (activities.length === 0) return null;
  const counts = { stool: 0, urine: 0, photo: 0 };
  for (const { kind } of activities) counts[kind] += 1;
  const entries = activities.map((activity) => ({
    ...activity,
    time: typeof activity.recordedAt === "string" ? Date.parse(activity.recordedAt) : NaN,
  }));
  // Older records have no time. Keep their recorded order and omit the missing time.
  if (entries.every(({ time }) => Number.isFinite(time))) entries.sort((a, b) => a.time - b.time);
  const photos = entries.flatMap(({ photo }) => (photo ? [photo] : []));
  // 같은 사진이 두 번 있어도 순서가 겹치지 않게 목록 위치로 센다
  const photoOrder = entries.map((_, position) => entries.slice(0, position).filter(({ photo }) => photo).length);

  return (
    <section className={styles.summary} aria-label="선택한 산책의 활동">
      <h3>산책 중 남긴 기록</h3>
      <ul className={styles.counts} aria-label="활동 횟수">
        {(["stool", "urine", "photo"] as const).filter((kind) => counts[kind] > 0).map((kind) => (
          <li key={kind} data-kind={kind}>{activityLabels[kind]} <strong>{counts[kind]}</strong></li>
        ))}
      </ul>
      <ol className={styles.timeline} aria-label="산책 활동 목록">
        {entries.map(({ kind, recordedAt, time, photo }, index) => (
          <li key={index} data-kind={kind}>
            <span className={styles.icon} aria-hidden="true">
              <svg viewBox="0 0 24 24"><path d={activityIconPaths[kind]} /></svg>
            </span>
            <span className={styles.entry}>
              <strong>{activityLabels[kind]}</strong>
              {recordedAt && Number.isFinite(time) && <time dateTime={recordedAt}>{formatClock(recordedAt)}</time>}
            </span>
            {photo && (() => {
              const order = photoOrder[index];
              return (
                <button type="button" className={styles.thumbnail}
                  ref={(element) => { thumbnails.current[order] = element; }}
                  aria-label={`사진 크게 보기 (${order + 1} / ${photos.length})`}
                  onClick={() => setViewing(order)}>
                  {/* eslint-disable-next-line @next/next/no-img-element -- 사진은 브라우저 내 데이터 URL이다 */}
                  <img src={photo} alt="" width={54} height={54} loading="lazy" />
                </button>
              );
            })()}
          </li>
        ))}
      </ol>
      {viewing !== null && (
        <WalkPhotoViewer photos={photos} initialIndex={viewing} onClose={() => {
          const opener = thumbnails.current[viewing];
          setViewing(null);
          requestAnimationFrame(() => opener?.focus({ preventScroll: true }));
        }} />
      )}
    </section>
  );
}
