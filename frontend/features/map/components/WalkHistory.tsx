"use client";
import { PetDescription } from "@/features/pet/components/PetDescription";
import Link from "next/link";
import { useEffect, useState } from "react";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { WalkShareButton } from "./WalkShareButton";
import { WalkActivitySummary } from "./WalkActivitySummary";
import { Icon } from "@/components/Icon";
import type { WalkRecord } from "@/features/map/types/WalkRecord";
import {
  dayOfMonth,
  formatHourMinute,
  formatMinutes,
  formatMonthDay,
  formatTimeRange,
  formatYearMonth,
  walkDistanceText,
  walkEndedAt,
  walkMinutes,
  weekdayLabel,
} from "@/features/map/utils/walkRecord";
import { NaverWalkRoutesCanvas } from "./NaverWalkRoutesCanvas";
import { StaticWalkRoutesCanvas } from "./StaticWalkRoutesCanvas";
import { useWalkHistory } from "../hooks/useWalkHistory";
import styles from "./WalkHistory.module.css";

type Props = {
  pet: { id: string; name: string; mode: string };
  // 처음 열 날짜(YYYY-MM-DD). 없으면 오늘이다.
  initialDate?: string | null;
  refreshKey?: string;
  onDateChange?: (date: string) => void;
};

const STATUS_LABEL: Record<WalkRecord["status"], string> = {
  ENDED: "끝냄",
  INTERRUPTED: "중단됨",
  IN_PROGRESS: "산책 중",
};

function summary(walk: WalkRecord): string {
  const base = `${formatMinutes(walkMinutes(walk))} · ${walkDistanceText(walk)}`;
  return walk.status === "INTERRUPTED"
    ? `${base} · 마지막 기록 ${formatHourMinute(walkEndedAt(walk))}`
    : base;
}

// 달력 아래에 선택한 날짜의 기록을 보여 주고, 지도는 기록을 열었을 때 표시한다.
export function WalkHistory({ pet, initialDate, onDateChange, refreshKey }: Props) {
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const [naverFailed, setNaverFailed] = useState(false);
  const history = useWalkHistory(pet.id, initialDate, refreshKey);
  const { walks, selected } = history;
  useEffect(() => { onDateChange?.(selected); }, [selected, onDateChange]);
  const [pickedId, setPickedId] = useState<string | null>(null);
  const [open, setOpen] = useState<{ date: string; id: string } | null>(null);
  const selectedWalk = open?.date === selected
    ? walks.find((walk) => walk.walkId === (pickedId ?? open.id)) ?? null
    : null;
  const selectedId = selectedWalk?.walkId ?? null;
  const { items: activities } = useWalkActivities(selectedId);
  const canvasProps = { walks, selectedId, activities, onSelect: setPickedId };
  const first = history.dates[0];
  const weekdays = ["일", "월", "화", "수", "목", "금", "토"];

  return (
    <div className={styles.stage} data-mode={pet.mode} aria-busy={history.pending}>
      <header className={styles.historyHeading}>
        <Link href="/home" className={styles.back} aria-label="홈으로 돌아가기"><Icon name="chevron" size={20} /></Link>
        <h1>산책 기록</h1>
      </header>
      <section className={styles.week} aria-label="월간 산책 달력">
        <div className={styles.weekHead}>
          <span>{formatYearMonth(first)}</span>
          <span className={styles.weekNav}>
            <button
              type="button"
              className={styles.navButton + " " + styles.flip}
              aria-label="이전 달"
              onClick={() => history.moveMonth(-1)}
            >
              <Icon name="chevron" size={18} />
            </button>
            <button
              type="button"
              className={styles.navButton}
              aria-label="다음 달"
              disabled={!history.canGoNext}
              onClick={() => history.moveMonth(1)}
            >
              <Icon name="chevron" size={18} />
            </button>
          </span>
        </div>
        <div className={styles.weekdays} aria-hidden="true">{weekdays.map((day) => <span key={day}>{day}</span>)}</div>
        <ol className={styles.days}>
          {Array.from({ length: weekdays.indexOf(weekdayLabel(first)) }, (_, offset) => <li key={`blank-${offset}`} aria-hidden="true" />)}
          {history.dates.map((date) => {
            const count = history.days[date]?.walks.length ?? 0;
            return (
              <li key={date} className={count > 0 ? styles.hasWalk : undefined}>
                <button
                  type="button"
                  className={styles.day}
                  aria-pressed={date === selected}
                  aria-label={`${formatMonthDay(date)} ${weekdayLabel(date)}요일${count > 0 ? `, 산책 ${count}번` : ""}`}
                  onClick={() => history.select(date)}
                >
                  <b>{dayOfMonth(date)}</b>
                  <span className={styles.dot} aria-hidden="true" />
                </button>
              </li>
            );
          })}
        </ol>
      </section>

      <aside className={styles.sheet} aria-label={`${formatMonthDay(selected)}의 산책`}>
        <h2>
          {formatMonthDay(selected)}의 산책
          {walks.length > 0 && <small>{walks.length}번</small>}
        </h2>
        {history.error && (
          <p className={styles.error} role="alert">
            {history.error}{" "}
            <button type="button" className="button" onClick={history.retry}>다시 불러오기</button>
          </p>
        )}
        {!history.error && history.failedSelected && (
          <p className={styles.error} role="alert">
            이 날의 산책을 불러오지 못했어요.{" "}
            <button type="button" className="button" onClick={history.retry}>다시 불러오기</button>
          </p>
        )}
        {history.pending && <p className={styles.status} role="status">불러오는 중이에요…</p>}
        {!history.pending && !history.error && !history.failedSelected && walks.length === 0 && (
          <>
            <p className={styles.empty}>
              <PetDescription name={pet.name} suffix="와 함께한 산책,">이 날은 아직 기록이 없어요.</PetDescription>
            </p>
          </>
        )}
        {walks.length > 0 && (
          <ul className={styles.list}>
            {walks.map((walk) => (
              <li key={walk.walkId}>
                <button
                  type="button"
                  className={styles.item + (walk.status === "INTERRUPTED" ? " " + styles.paused : "")}
                  aria-expanded={walk.walkId === selectedId}
                  onClick={() => {
                    setPickedId(null);
                    setOpen(walk.walkId === selectedId ? null : { date: selected, id: walk.walkId });
                  }}
                >
                  <span className={styles.badgeIcon}>
                    <Icon name={walk.status === "INTERRUPTED" ? "clock" : "route"} size={22} />
                  </span>
                  <span className={styles.times}>
                    <strong>{formatTimeRange(walk)}</strong>
                    <span>{summary(walk)}</span>
                  </span>
                  <span className={styles.badge}>{STATUS_LABEL[walk.status]}</span>
                  <Icon name="chevron" size={16} />
                </button>
              </li>
            ))}
          </ul>
        )}
        {selectedWalk && <section className={styles.details} aria-label="선택한 산책 상세">
          <h3>걸었던 길</h3>
          <div className={styles.mapFrame}>
        {clientId && !naverFailed ? (
          <NaverWalkRoutesCanvas {...canvasProps} clientId={clientId} onUnavailable={() => setNaverFailed(true)} />
        ) : (
          <StaticWalkRoutesCanvas {...canvasProps} />
        )}
      </div>
        <WalkActivitySummary activities={activities} />
        {selectedWalk.status !== "IN_PROGRESS" && (
          <WalkShareButton
            key={selectedWalk.walkId}
            points={selectedWalk.points}
            activities={activities}
            date={formatMonthDay(selected)}
            distance={walkDistanceText(selectedWalk)}
            duration={formatMinutes(walkMinutes(selectedWalk))}
          />
        )}
        </section>}
        {history.sample && (
          <p className={styles.note}>
            데모 계정에서는 예시 산책을 보여 드려요. 로그인하면 내 산책 기록이 나타나요.
          </p>
        )}
      </aside>
    </div>
  );
}
