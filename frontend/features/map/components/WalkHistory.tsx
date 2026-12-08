"use client";
import Link from "next/link";
import { PetDescription } from "@/features/pet/components/PetDescription";
import { useEffect, useState } from "react";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { WalkShareButton } from "./WalkShareButton";
import { WalkActivitySummary } from "./WalkActivitySummary";
import { Icon } from "@/components/Icon";
import type { WalkRecord } from "@/features/map/types/WalkRecord";
import {
  RECENT_WALK_COUNT,
  arrangeWalkList,
  dayOfMonth,
  formatMinutes,
  formatMonthDay,
  formatYearMonth,
  walkDistanceText,
  walkEndedAt,
  walkMinutes,
  weekdayLabel,
} from "@/features/map/utils/walkRecord";
import { NaverWalkRoutesCanvas } from "./NaverWalkRoutesCanvas";
import { StaticWalkRoutesCanvas } from "./StaticWalkRoutesCanvas";
import { useWalkHistory } from "../hooks/useWalkHistory";
import { isDemoWalkId } from "../utils/walk";
import { WalkDeleteButton } from "./WalkDeleteButton";
import { pathDistance } from "../utils/walk";
import { fitPoints, routeSegments } from "../utils/walkRoutes";
import styles from "./WalkHistory.module.css";

type Props = {
  pet: { id: string; name: string; mode: string };
  // 처음 열 날짜(YYYY-MM-DD). 없으면 오늘이다.
  initialDate?: string | null;
  refreshKey?: string;
  onDateChange?: (date: string) => void;
  // 일반 모드는 홈 카드에서 들어오므로 홈으로 돌아가는 제목을 직접 그린다(#979-S1)
  standalone?: boolean;
};

const clock = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", hour: "numeric", minute: "2-digit", hour12: true,
});
const spokenClock = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", hour: "numeric", minute: "numeric", hour12: true,
});

function spokenTime(date: Date) {
  const parts = spokenClock.formatToParts(date);
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((item) => item.type === type)?.value;
  return `${part("dayPeriod")} ${part("hour")}시 ${Number(part("minute"))}분`;
}

function WalkHistoryRow({ walk, selected, onSelect }: { walk: WalkRecord; selected: boolean; onSelect: () => void }) {
  const { items } = useWalkActivities(walk.walkId);
  const photos = items.filter(({ kind }) => kind === "photo");
  const points = fitPoints([...walk.points, ...photos.map(({ point }) => point)]);
  const route = points.slice(0, walk.points.length);
  const start = new Date(walk.startedAt);
  const end = new Date(walkEndedAt(walk));
  const from = clock.format(start);
  const to = clock.format(end);
  const range = `${from} – ${from.slice(0, 2) === to.slice(0, 2) ? to.slice(3) : to}`;
  const meters = pathDistance(walk.points);
  const distance = meters < 100 ? String(Math.round(meters)) : (meters / 1000).toFixed(2);
  const duration = formatMinutes(walkMinutes(walk));
  const state = walk.status === "ENDED" ? "종료" : walk.status === "IN_PROGRESS" ? "진행 중" : "중단";
  const label = `${spokenTime(start)}부터 ${spokenTime(end)}까지, ${distance}${meters < 100 ? "미터" : "킬로미터"}, ${duration}, ${state}${photos.length ? `, 사진 ${photos.length}장` : ""}`;
  const coords = (point: { x: number; y: number }) => ({ cx: 6 + point.x * .4, cy: 6 + point.y * .4 });
  return (
    <li>
      <a className={styles.item} href="#walk-history-details" aria-label={label}
        aria-current={selected ? "true" : undefined} onClick={onSelect}>
        <svg className={styles.thumbnail} data-empty={!route.length} viewBox="0 0 52 52" aria-hidden="true">
          {route.length ? <>
            {routeSegments(route).filter(({ gap }) => !gap).map(({ points: segment }, index) => (
              <polyline key={index} points={segment.map((point) => {
                const { cx, cy } = coords(point);
                return `${cx},${cy}`;
              }).join(" ")} />
            ))}
            {points.slice(route.length).map((point, index) => <circle key={index} {...coords(point)} r="2.1" />)}
            <circle {...coords(route[0])} r="2.7" />
            <circle className={styles.finishDot} {...coords(route[route.length - 1])} r="2.7" />
          </> : <circle cx="26" cy="26" r="4" strokeDasharray="1.6 2.2" />}
        </svg>
        <span className={styles.times}>
          <strong>{range}<small className={styles.rowState}>{state}</small></strong>
          <span className={styles.stats}>
            <span className={styles.distance}>{distance}{meters < 100 ? "m" : "km"}</span>
            <span className={styles.separator} />
            <span>{duration}</span>
            {photos.length > 0 && <>
              <span className={styles.separator} />
              <span className={styles.photos}><Icon name="camera" size={13} />{photos.length}</span>
            </>}
          </span>
        </span>
        <Icon name="chevron" size={14} />
      </a>
    </li>
  );
}

// 달력 아래에 선택한 날짜의 기록을 보여 주고, 지도는 기록을 열었을 때 표시한다.
export function WalkHistory({ pet, initialDate, onDateChange, refreshKey, standalone = false }: Props) {
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const [naverFailed, setNaverFailed] = useState(false);
  const history = useWalkHistory(pet.id, initialDate, refreshKey);
  const { walks, selected } = history;
  const [listLimit, setListLimit] = useState<{ date: string; count: number } | null>(null);
  const visibleCount = listLimit?.date === selected ? listLimit.count : RECENT_WALK_COUNT;
  const [emptyOpenDate, setEmptyOpenDate] = useState<string | null>(null);
  const emptyOpen = emptyOpenDate === selected;
  const { walks: latestWalks, empty: emptyWalks } = arrangeWalkList(walks);
  useEffect(() => { onDateChange?.(selected); }, [selected, onDateChange]);
  const [pickedId, setPickedId] = useState<string | null>(null);
  const [open, setOpen] = useState<{ date: string; id: string } | null>(null);
  const selectedWalk = open?.date === selected
    ? walks.find((walk) => walk.walkId === (pickedId ?? open.id)) ?? null
    : null;
  const selectedId = selectedWalk?.walkId ?? null;
  const { items: activities, status: activityStatus, retry: retryActivities } = useWalkActivities(selectedId);
  const canvasProps = { walks, selectedId, activities, onSelect: setPickedId };
  const first = history.dates[0];
  const weekdays = ["일", "월", "화", "수", "목", "금", "토"];

  return (
    <div className={styles.stage} data-mode={pet.mode} aria-busy={history.pending}>
      {/* 기억의 정원은 제목과 다이어리 칸, "산책 기록 / 추억 핀" 전환을 추억 지도(MapScreen)가 그린다(#979-S2) */}
      {standalone && <header className={styles.historyHeading}>
        <Link href="/home" className={styles.back} aria-label="홈으로 돌아가기"><Icon name="chevron" size={20} /></Link>
        <h1>산책 기록</h1>
      </header>}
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
            {latestWalks.slice(0, visibleCount).map((walk) => (
              <WalkHistoryRow key={walk.walkId} walk={walk} selected={walk.walkId === selectedId}
                onSelect={() => {
                  setPickedId(null);
                  setOpen({ date: selected, id: walk.walkId });
                }} />
            ))}
          </ul>
        )}
        {latestWalks.length > visibleCount && <button type="button" className={styles.listToggle}
          onClick={() => setListLimit({ date: selected, count: visibleCount + 5 })}>
          이전 산책 더 보기 ({latestWalks.length - visibleCount})
        </button>}
        {visibleCount > RECENT_WALK_COUNT && <button type="button" className={styles.listToggle}
          onClick={() => setListLimit(null)}>
          최근 {RECENT_WALK_COUNT}개만 보기
        </button>}
        {emptyWalks.length > 0 && <>
          <button type="button" className={styles.listToggle} aria-expanded={emptyOpen} aria-controls="walk-history-empty"
            onClick={() => setEmptyOpenDate(emptyOpen ? null : selected)}>
            {emptyOpen ? "거리 없이 끝난 기록 접기" : `거리 없이 끝난 기록 ${emptyWalks.length}개`}
          </button>
          {emptyOpen && <ul id="walk-history-empty" className={styles.list}>
            {emptyWalks.map((walk) => (
              <WalkHistoryRow key={walk.walkId} walk={walk} selected={walk.walkId === selectedId}
                onSelect={() => {
                  setPickedId(null);
                  setOpen({ date: selected, id: walk.walkId });
                }} />
            ))}
          </ul>}
        </>}
        <div id="walk-history-details" className={styles.detailAnchor}>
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
            activityStatus={activityStatus} retryActivities={retryActivities}
            points={selectedWalk.points}
            activities={activities}
            date={formatMonthDay(selected)}
            distance={walkDistanceText(selectedWalk)}
            duration={formatMinutes(walkMinutes(selectedWalk))}
            mapWalkId={!history.sample && !isDemoWalkId(selectedWalk.walkId) ? selectedWalk.walkId : null}
          />
        )}
        {selectedWalk.status !== "IN_PROGRESS" && !history.sample && !isDemoWalkId(selectedWalk.walkId) && (
          <WalkDeleteButton key={`delete-${selectedWalk.walkId}`} onDelete={() => history.removeWalk(selectedWalk.walkId)} />
        )}
        </section>}
        </div>
        {history.sample && (
          <p className={styles.note}>
            데모 계정에서는 예시 산책을 보여 드려요. 로그인하면 내 산책 기록이 나타나요.
          </p>
        )}
      </aside>
    </div>
  );
}
