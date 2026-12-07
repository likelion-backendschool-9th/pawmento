import { formatClock } from "../utils/walkRecord";
import { activityIconPaths, activityLabels, type WalkActivity } from "../utils/walkActivities";
import styles from "./WalkActivitySummary.module.css";

type Props = { activities: readonly WalkActivity[] };

export function WalkActivitySummary({ activities }: Props) {
  if (activities.length === 0) return null;
  const counts = { stool: 0, urine: 0, photo: 0 };
  for (const { kind } of activities) counts[kind] += 1;
  const entries = activities.map((activity) => ({
    ...activity,
    time: typeof activity.recordedAt === "string" ? Date.parse(activity.recordedAt) : NaN,
  }));
  // Older records have no time. Keep their recorded order and omit the missing time.
  if (entries.every(({ time }) => Number.isFinite(time))) entries.sort((a, b) => a.time - b.time);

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
            {photo && (
              // eslint-disable-next-line @next/next/no-img-element -- 사진은 브라우저 내 데이터 URL이다
              <img src={photo} alt="산책 중 남긴 사진" width={54} height={54} loading="lazy" />
            )}
          </li>
        ))}
      </ol>
    </section>
  );
}
