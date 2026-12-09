"use client";
import { PetDescription } from "@/features/pet/components/PetDescription";
import { CalendarView } from "@/features/diary/components/CalendarView";
import calendarStyles from "@/features/diary/components/Calendar.module.css";
import { SettingsHeading } from "@/features/mypage/components/SettingsHeading";
import { useEffect, useRef, useState } from "react";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { Icon } from "@/components/Icon";
import { formatDate } from "@/lib/date";
import type { WalkRecord } from "@/features/map/types/WalkRecord";
import {
  RECENT_WALK_COUNT,
  arrangeWalkList,
  formatMinutes,
  formatMonthDay,
  walkEndedAt,
  walkMinutes,
} from "@/features/map/utils/walkRecord";
import { useWalkHistory } from "../hooks/useWalkHistory";
import { isDemoWalkId, pathDistance } from "../utils/walk";
import { walkTimeRange } from "../utils/walkRecordDialog";
import { WalkRecordDialog } from "./WalkRecordDialog";
import { fitPoints, routeSegments } from "../utils/walkRoutes";
import styles from "./WalkHistory.module.css";

type Props = {
  pet: { id: string; name: string; mode: string };
  // 처음 열 날짜(YYYY-MM-DD). 없으면 오늘이다.
  initialDate?: string | null;
  refreshKey?: string;
  onDateChange?: (date: string) => void;
  // 기억의 정원에서는 추억 지도 화면이 제목을 표시한다.
  standalone?: boolean;
};

const spokenClock = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", hour: "numeric", minute: "numeric", hour12: true,
});

function spokenTime(date: Date) {
  const parts = spokenClock.formatToParts(date);
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((item) => item.type === type)?.value;
  return `${part("dayPeriod")} ${part("hour")}시 ${Number(part("minute"))}분`;
}

function WalkHistoryRow({ walk, selected, onSelect }: { walk: WalkRecord; selected: boolean; onSelect: (row: HTMLButtonElement) => void }) {
  const { items } = useWalkActivities(walk.walkId);
  const photos = items.filter(({ kind }) => kind === "photo");
  const points = fitPoints([...walk.points, ...photos.map(({ point }) => point)]);
  const route = points.slice(0, walk.points.length);
  const start = new Date(walk.startedAt);
  const end = new Date(walkEndedAt(walk));
  const range = walkTimeRange(walk);
  const meters = pathDistance(walk.points);
  const distance = meters < 100 ? String(Math.round(meters)) : (meters / 1000).toFixed(2);
  const duration = formatMinutes(walkMinutes(walk));
  const state = walk.status === "ENDED" ? "종료" : walk.status === "IN_PROGRESS" ? "진행 중" : "중단";
  const label = `${spokenTime(start)}부터 ${spokenTime(end)}까지, ${distance}${meters < 100 ? "미터" : "킬로미터"}, ${duration}, ${state}${photos.length ? `, 사진 ${photos.length}장` : ""}`;
  const coords = (point: { x: number; y: number }) => ({ cx: 6 + point.x * .4, cy: 6 + point.y * .4 });
  return (
    <li>
      <button type="button" className={`${calendarStyles.recordLink} ${styles.item}`} aria-label={label} aria-haspopup="dialog"
        aria-current={selected ? "true" : undefined} onClick={(event) => onSelect(event.currentTarget)}>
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
      </button>
    </li>
  );
}

// 달력 아래에 선택한 날짜의 기록을 보여 주고, 기록 하나를 누르면 창으로 띄운다(#1007-S17).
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
  const [open, setOpen] = useState<{ date: string; id: string } | null>(null);
  // 창을 닫으면 누른 산책 줄로 초점을 돌린다
  const opener = useRef<HTMLButtonElement | null>(null);
  // 지운 산책은 목록에서 빠지므로 창도 함께 닫힌다(#1007-S18)
  const selectedWalk = open?.date === selected ? walks.find((walk) => walk.walkId === open.id) ?? null : null;
  const selectedId = selectedWalk?.walkId ?? null;
  const openWalk = (walk: WalkRecord) => (row: HTMLButtonElement) => {
    opener.current = row;
    setOpen({ date: selected, id: walk.walkId });
  };
  const closeWalk = () => {
    setOpen(null);
    opener.current?.focus({ preventScroll: true });
  };
  const counts = Object.fromEntries(Object.entries(history.days)
    .filter(([date]) => date.startsWith(history.month))
    .map(([date, day]) => [date, day.walks.length]));

  return (
    <div className={styles.stage} data-mode={pet.mode} aria-busy={history.pending}>
      {/* 기억의 정원은 제목과 다이어리 칸, "산책 기록 / 추억 핀" 전환을 추억 지도(MapScreen)가 그린다(#979-S2) */}
      {standalone && <SettingsHeading label="WALK HISTORY" title="산책 기록" />}
      <div className={calendarStyles.archive}>
        <section aria-label="월간 산책 달력">
          <CalendarView month={history.month} selected={selected} currentDate={history.today} counts={counts}
            describeCount={(date, count) => {
              // 재조회가 실패해도 이미 표시 중인 건수는 날짜 버튼에서도 읽을 수 있어야 한다.
              if (count !== undefined) return `산책 ${count}번`;
              return history.error || history.failedDates.includes(date)
                ? "산책 기록을 불러오지 못했어요" : "기록 건수 확인 중";
            }}
            onMonthChange={history.selectMonth} onSelect={history.select} onToday={() => history.select(history.today)} />
        </section>

        <section aria-label={`${formatMonthDay(selected)}의 산책`}>
          <h2 className={calendarStyles.dayHeading}>
            <span><time dateTime={selected}>{formatDate(selected)}</time>{walks.length > 0 && <small className={styles.count}>{walks.length}번</small>}</span>
            <Icon name="paw" size={19} />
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
            <ul className={calendarStyles.recordList}>
              {latestWalks.slice(0, visibleCount).map((walk) => (
                <WalkHistoryRow key={walk.walkId} walk={walk} selected={walk.walkId === selectedId}
                  onSelect={openWalk(walk)} />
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
            {emptyOpen && <ul id="walk-history-empty" className={calendarStyles.recordList}>
              {emptyWalks.map((walk) => (
                <WalkHistoryRow key={walk.walkId} walk={walk} selected={walk.walkId === selectedId}
                  onSelect={openWalk(walk)} />
              ))}
            </ul>}
          </>}
          {selectedWalk && <WalkRecordDialog key={selectedWalk.walkId} walk={selectedWalk} mode={pet.mode}
            demo={history.sample || isDemoWalkId(selectedWalk.walkId)} clientId={clientId}
            mapUnavailable={naverFailed} onMapUnavailable={() => setNaverFailed(true)}
            onDelete={() => history.removeWalk(selectedWalk.walkId)} onClose={closeWalk} />}
          {history.sample && (
            <p className={styles.note}>
              데모 계정에서는 예시 산책을 보여 드려요. 로그인하면 내 산책 기록이 나타나요.
            </p>
          )}
        </section>
      </div>
    </div>
  );
}
