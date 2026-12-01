import { isCalendarDate } from "../../../lib/calendar.ts";
import { today } from "../../../lib/date.ts";

// 화면의 선택 정밀도만 표현한다. 모르는 월·일을 채우거나 나이로 환산하지 않는다.
export function isBirthSelection(value: string): boolean {
  if (isCalendarDate(value)) return true;
  if (!/^\d{4}(?:-\d{2})?$/.test(value)) return false;
  const year = Number(value.slice(0, 4));
  if (year < 1900 || year > 9999) return false;
  if (value.length === 4) return true;
  const month = Number(value.slice(5, 7));
  return month >= 1 && month <= 12;
}

export function validBirthSelection(value: string, max = today()): boolean {
  return isBirthSelection(value) && value <= max.slice(0, value.length);
}

export function birthSelectionError(value: string, max = today()): string | undefined {
  if (!value) return;
  if (!isBirthSelection(value)) return "올바른 출생 연도, 연·월 또는 날짜를 선택해 주세요.";
  if (!validBirthSelection(value, max)) return "오늘보다 미래의 출생 정보는 선택할 수 없어요.";
}

export function birthSelectionLabel(value: string): string {
  if (!isBirthSelection(value)) return "아는 부분까지만 선택해 주세요";
  const year = Number(value.slice(0, 4));
  if (value.length === 4) return `${year}년생`;
  const month = Number(value.slice(5, 7));
  if (value.length === 7) return `${year}년 ${month}월생`;
  return `${year}년 ${month}월 ${Number(value.slice(8, 10))}일`;
}
