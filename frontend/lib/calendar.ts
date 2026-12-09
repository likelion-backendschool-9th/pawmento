// 달력이 다루는 연월은 0001-01부터 9999-12까지다.
export function isCalendarMonth(value: string, latest = "9999-12") {
  return /^\d{4}-(0[1-9]|1[0-2])$/.test(value) && value >= "0001-01" && value <= latest;
}
export function calendarMonth(value: string) {
  if (!isCalendarMonth(value)) throw Error("올바른 연월을 선택해 주세요.");
  const date = new Date(`${value}-01T12:00:00Z`);
  const last = new Date(date);
  last.setUTCMonth(last.getUTCMonth() + 1);
  last.setUTCDate(0);
  return { year: date.getUTCFullYear(), month: date.getUTCMonth() + 1, first: date.getUTCDay(), days: last.getUTCDate() };
}
// 주소의 date처럼 바깥에서 받은 날짜도 달력이 그릴 수 있는 범위(0001-01-01~9999-12-31)의 실제 날짜만 받는다
export function isCalendarDate(value: string, latest = "9999-12-31") {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || value > latest || !isCalendarMonth(value.slice(0, 7))) return false;
  const day = Number(value.slice(8));
  return day >= 1 && day <= calendarMonth(value.slice(0, 7)).days;
}
export function calendarMonthFromYear(year: string, month: number) {
  if (!/^\d{1,4}$/.test(year)) return null;
  const result = `${year.padStart(4, "0")}-${String(month).padStart(2, "0")}`;
  return isCalendarMonth(result) ? result : null;
}
export function shiftCalendarMonth(value: string, delta: number) {
  const { year, month } = calendarMonth(value);
  const index = Math.max(12, Math.min(9999 * 12 + 11, year * 12 + month - 1 + delta));
  return `${String(Math.floor(index / 12)).padStart(4, "0")}-${String(index % 12 + 1).padStart(2, "0")}`;
}
export function swipeMonthDirection(dx: number, dy: number): -1 | 0 | 1 {
  if (Math.abs(dx) < 48 || Math.abs(dx) <= Math.abs(dy) * 1.25) return 0;
  return dx < 0 ? 1 : -1;
}
