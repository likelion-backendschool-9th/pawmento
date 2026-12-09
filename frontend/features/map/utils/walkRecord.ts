import type { WalkDayList, WalkRecord, WalkDayNavigation } from "../types/WalkRecord.ts";
import { isCalendarDate, isCalendarMonth } from "../../../lib/calendar.ts";
import { formatDistance, pathDistance } from "./walk.ts";

const SEOUL_OFFSET_MS = 9 * 60 * 60 * 1000;
const WEEKDAYS = ["일", "월", "화", "수", "목", "금", "토"];

// 서버는 `YYYY-MM-DD`만 받는다. 달력에 없는 날(2026-02-30 등)도 거른다.
export function isValidDate(value: string): boolean {
  return isCalendarDate(value);
}

const pad = (value: number) => String(value).padStart(2, "0");

// 시각이 속한 날(Asia/Seoul). 서버가 산책의 날짜를 정하는 기준과 같다.
export function seoulDate(isoOrMs: string | number): string {
  const ms = typeof isoOrMs === "number" ? isoOrMs : Date.parse(isoOrMs);
  const shifted = new Date(ms + SEOUL_OFFSET_MS);
  return `${shifted.getUTCFullYear()}-${pad(shifted.getUTCMonth() + 1)}-${pad(shifted.getUTCDate())}`;
}

export function shiftDate(date: string, days: number): string {
  const [year, month, day] = date.split("-").map(Number);
  const shifted = new Date(Date.UTC(year, month - 1, day + days));
  return `${shifted.getUTCFullYear()}-${pad(shifted.getUTCMonth() + 1)}-${pad(shifted.getUTCDate())}`;
}

// 끝 날짜를 포함해 과거로 count일. 오래된 날이 앞에 온다.
export function datesEndingAt(last: string, count: number): string[] {
  return Array.from({ length: count }, (_, index) => shiftDate(last, index - count + 1));
}

export function weekdayLabel(date: string): string {
  const [year, month, day] = date.split("-").map(Number);
  return WEEKDAYS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()];
}

export function dayOfMonth(date: string): number {
  return Number(date.slice(8, 10));
}

export function formatMonthDay(date: string): string {
  return `${Number(date.slice(5, 7))}월 ${dayOfMonth(date)}일`;
}

// "오전 10:00" 처럼 한국 시각으로 적는다.
export function formatClock(iso: string): string {
  const shifted = new Date(Date.parse(iso) + SEOUL_OFFSET_MS);
  const hours = shifted.getUTCHours();
  const period = hours < 12 ? "오전" : "오후";
  const twelve = hours % 12 === 0 ? 12 : hours % 12;
  return `${period} ${twelve}:${pad(shifted.getUTCMinutes())}`;
}

// 산책이 끝난 시각. 중단된 산책은 마지막 좌표를 받은 시각이다.
export function walkEndedAt(walk: WalkRecord): string {
  return (
    walk.endedAt ??
    walk.points[walk.points.length - 1]?.recordedAt ??
    walk.startedAt
  );
}

// 결과창과 기록 목록이 같은 종료 시각을 쓴다. 중단/좌표 없음은 마지막 좌표/시작 시각으로 끝낸다.
export function walkSeconds(walk: WalkRecord): number {
  if (typeof walk.activeSeconds === "number" && Number.isSafeInteger(walk.activeSeconds) && walk.activeSeconds >= 0) return walk.activeSeconds;
  const span = Date.parse(walkEndedAt(walk)) - Date.parse(walk.startedAt);
  return Number.isFinite(span) && span > 0 ? Math.floor(span / 1000) : 0;
}

export function walkMinutes(walk: WalkRecord): number {
  return Math.round(walkSeconds(walk) / 60);
}

export function formatMinutes(minutes: number): string {
  if (minutes < 60) return `${minutes}분`;
  const rest = minutes % 60;
  return rest === 0 ? `${Math.floor(minutes / 60)}시간` : `${Math.floor(minutes / 60)}시간 ${rest}분`;
}

export function walkDistanceText(walk: WalkRecord): string {
  const { value, unit } = formatDistance(pathDistance(walk.points));
  return `${value}${unit}`;
}

// "00:20" 처럼 한국 시각의 시:분만 적는다.
export function formatHourMinute(iso: string): string {
  const shifted = new Date(Date.parse(iso) + SEOUL_OFFSET_MS);
  return `${pad(shifted.getUTCHours())}:${pad(shifted.getUTCMinutes())}`;
}

// 시작과 끝 시각을 "오전 10:00 – 10:42"로 적는다. 끝이 다른 오전·오후이면 끝에도 붙인다.
export function formatTimeRange(walk: WalkRecord): string {
  const start = formatClock(walk.startedAt);
  const end = formatClock(walkEndedAt(walk));
  return start.slice(0, 2) === end.slice(0, 2)
    ? `${start} – ${end.slice(3)}`
    : `${start} – ${end}`;
}

const DAY_MS = 24 * 60 * 60 * 1000;

// 다음 한국 자정까지 남은 시간(밀리초). 화면이 켜진 채 날짜가 바뀌는 순간에 "오늘"을 다시 계산하려고 쓴다.
export function msUntilNextSeoulMidnight(nowMs: number): number {
  const sinceMidnight = (nowMs + SEOUL_OFFSET_MS) % DAY_MS;
  return DAY_MS - sinceMidnight;
}

// 한국 날짜가 바뀌면 "오늘"과 다음 주 상한을 새 날짜로 옮긴다.
// 지난 "오늘"을 보고 있었다면 새 오늘로 따라가고, 과거를 보고 있었다면 보던 날을 그대로 둔다.
// 보던 날이 새 주 범위(7일) 밖으로 밀려나면 새 오늘로 옮긴다.
export function followToday(navigation: WalkDayNavigation, now: string, span = 7): WalkDayNavigation {
  if (navigation.today === now) return navigation;
  const weekEnd = navigation.weekEnd === navigation.today ? now : navigation.weekEnd;
  const first = shiftDate(weekEnd, -(span - 1));
  const selected =
    navigation.selected === navigation.today || navigation.selected < first || navigation.selected > weekEnd
      ? weekEnd
      : navigation.selected;
  return { today: now, weekEnd, selected };
}

// 처음 열 날짜를 정한다. 요청한 날짜가 올바른 날짜이고 오늘을 넘지 않으면 그날을, 아니면 오늘을 연다.
// 산책을 끝낸 직후에는 그 산책이 시작한 날(한국 시각)을 열어, 자정을 넘긴 산책도 바로 보이게 한다.
export function initialNavigation(today: string, requested?: string | null): WalkDayNavigation {
  const day = requested && isValidDate(requested) && requested <= today ? requested : today;
  return { today, weekEnd: day, selected: day };
}

export function selectWalkDate(navigation: WalkDayNavigation, date: string): WalkDayNavigation {
  return isCalendarDate(date, navigation.today) ? { ...navigation, selected: date } : navigation;
}

export function selectWalkMonth(navigation: WalkDayNavigation, month: string): WalkDayNavigation {
  const latest = navigation.today.slice(0, 7);
  if (!isCalendarMonth(month, latest)) return navigation;
  return { ...navigation, selected: month === latest ? navigation.today : `${month}-01` };
}

// 산책 길 화면의 주소. 날짜를 주면 그날을 연다.
export function walkHistoryPath(petId: string, date?: string | null): string {
  const base = `/pets/${petId}/map/walks`;
  return date && isValidDate(date) ? `${base}/${date}` : base;
}

// 기록 목록이 처음 보여 주는 최근 산책 수
export const RECENT_WALK_COUNT = 3;

// 걸은 거리가 0m로 표시되고 끝난 산책. 시작하자마자 끝낸 기록이라 목록에서 따로 접는다.
export function isEmptyWalk(walk: WalkRecord): boolean {
  return walk.status !== "IN_PROGRESS" && Math.round(pathDistance(walk.points)) === 0;
}

// 그날 산책을 최신순으로 나눈다. 모두 빈 기록이면 접지 않고 그대로 보여 준다.
export function arrangeWalkList(walks: readonly WalkRecord[]): { walks: WalkRecord[]; empty: WalkRecord[] } {
  const latest = [...walks].sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt));
  const moved = latest.filter((walk) => !isEmptyWalk(walk));
  return moved.length ? { walks: moved, empty: latest.filter(isEmptyWalk) } : { walks: latest, empty: [] };
}

// 날짜별 산책에서 지운 산책을 뺀다(#967-S11). 지우기 전에 보낸 조회가 지운 뒤에 도착해도 지운 기록이 다시 보이지 않게
// 읽어 둔 목록과 새로 받은 응답 모두에 적용한다. 바뀐 날만 새 객체로 바꾼다
export function withoutDeletedWalks(byDate: Record<string, WalkDayList>, deleted: ReadonlySet<string>): Record<string, WalkDayList> {
  if (deleted.size === 0) return byDate;
  return Object.fromEntries(Object.entries(byDate).map(([date, day]) =>
    [date, day.walks.some((walk) => deleted.has(walk.walkId)) ? { ...day, walks: day.walks.filter((walk) => !deleted.has(walk.walkId)) } : day]));
}
