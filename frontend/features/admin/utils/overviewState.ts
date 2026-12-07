import type { ActivationDay, ActivationPeriod, ActivationRange } from "../types/adminOverview.ts";

const DAY = 86_400_000;

// 집계 값은 0 이상의 정수만 받는다 (#752-R1·R2)
export const isCount = (value: unknown): value is number =>
  typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
const toUtc = (date: string) => Date.parse(`${date}T00:00:00Z`);
const fromUtc = (time: number) => new Date(time).toISOString().slice(0, 10);

export function addDays(date: string, days: number) {
  return fromUtc(toUtc(date) + days * DAY);
}

// 종료일은 오늘이고 시작일은 종료일을 포함해 7일 또는 30일째 되는 날이다 (#752-R1)
export function activationRange(today: string, period: ActivationPeriod): ActivationRange {
  return { period, from: addDays(today, 1 - period), to: today };
}

// 기간 표시는 `2026.11.29–12.05`. 연도가 다르면 끝에도 연도를 붙인다
export function formatActivationRange({ from, to }: { from: string; to: string }) {
  const [fromYear, ...fromRest] = from.split("-");
  const [toYear, ...toRest] = to.split("-");
  return `${fromYear}.${fromRest.join(".")}–${fromYear === toYear ? "" : `${toYear}.`}${toRest.join(".")}`;
}

// 그래프·표의 날짜 이름 `12/5`
export function activationDayLabel(date: string) {
  const [, month, day] = date.split("-").map(Number);
  return `${month}/${day}`;
}

// 요청한 시작일부터 종료일까지 하루씩 오름차순이고 건수가 0 이상의 정수일 때만 맞는 응답이다 (#752-R1)
export function isActivationDays(value: unknown, { from, to }: { from: string; to: string }): value is ActivationDay[] {
  if (!Array.isArray(value)) return false;
  const length = (toUtc(to) - toUtc(from)) / DAY + 1;
  if (!Number.isInteger(length) || value.length !== length) return false;
  return value.every((day, index) => day && typeof day === "object"
    && day.date === addDays(from, index) && isCount(day.signupCount) && isCount(day.firstRecordCount));
}

// 그래프의 세로 최댓값. 10 단위로 올리고 최소 10이다
export function chartMax(days: ActivationDay[]) {
  const max = Math.max(0, ...days.flatMap((day) => [day.signupCount, day.firstRecordCount]));
  return Math.max(10, Math.ceil(max / 10) * 10);
}
