import { isCalendarDate } from "../../diary/utils/calendarMonth.ts";
import { today } from "../../../lib/date.ts";

// 화면의 선택 정밀도만 표현한다. 모르는 월·일을 채우거나 나이로 환산하지 않는다.
export function validBirthSelection(value: string, max = today()): boolean {
  if (isCalendarDate(value)) return value <= max;
  if (!/^\d{4}(?:-\d{2})?$/.test(value)) return false;
  const year = Number(value.slice(0, 4));
  if (year < 1900 || year > Number(max.slice(0, 4))) return false;
  if (value.length === 4) return true;
  const month = Number(value.slice(5, 7));
  return month >= 1 && month <= 12 && value <= max.slice(0, 7);
}

export function birthSelectionLabel(value: string): string {
  if (!validBirthSelection(value)) return "아는 부분까지만 선택해 주세요";
  const year = Number(value.slice(0, 4));
  if (value.length === 4) return `${year}년생`;
  const month = Number(value.slice(5, 7));
  if (value.length === 7) return `${year}년 ${month}월생`;
  return `${year}년 ${month}월 ${Number(value.slice(8, 10))}일`;
}
