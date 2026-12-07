import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

// 탈퇴한 지 30일이 지나지 않은 계정으로 로그인하면 서버가 409 WITHDRAWAL_PENDING과 복구 쿠키, 본문의 복구 키를 준다 (#155-S8·S9, #701-S7).
// 복구 창이 복구 요청에 실을 키. 회원 API가 409 본문에서 꺼내 붙인다. 키가 없으면 복구를 묻지 않는다 (#701-S7)
export function restoreKeyOf(cause: unknown): string | null {
  if (!(cause instanceof ApplicationError) || cause.code !== "WITHDRAWAL_PENDING") return null;
  const key = (cause as ApplicationError & { restoreKey?: unknown }).restoreKey;
  return typeof key === "string" && key ? key : null;
}

// 복구 실패. 복구를 거절당했으면(RESTORE_NOT_ALLOWED: 복구 쿠키 없음·만료·이미 씀, 마감 지남) 다시 로그인해야 하고,
// 그 밖의 실패는 쿠키가 남아 있으면 다시 시도할 수 있다 (#701-S8)
export function restoreFailure(cause: unknown): { message: string; retry: boolean } {
  if (cause instanceof ApplicationError && cause.code === "RESTORE_NOT_ALLOWED")
    return { message: cause.message, retry: false };
  return { message: "복구하지 못했어요. 잠시 뒤 다시 시도해 주세요.", retry: true };
}

export type RestoreDates = { withdrawnAt: string; restoreDeadline: string };

// 409 안내 본문의 탈퇴 시각과 복구 마감(탈퇴 + 30일). 회원 API가 오류에 붙인다 (#904)
export function restoreDatesOf(cause: unknown): RestoreDates | null {
  if (!(cause instanceof ApplicationError) || cause.code !== "WITHDRAWAL_PENDING") return null;
  const { withdrawnAt, restoreDeadline } = cause as ApplicationError & { withdrawnAt?: unknown; restoreDeadline?: unknown };
  return typeof withdrawnAt === "string" && typeof restoreDeadline === "string" ? { withdrawnAt, restoreDeadline } : null;
}

const koreanDate = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", year: "numeric", month: "long", day: "numeric" });
const seoulHourMinute = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul", hour: "numeric", minute: "numeric", hourCycle: "h23" });

// 마감은 그 시각부터 복구가 거절되므로 날짜와 한국 시각을 함께 보여 준다. 예: 2026년 12월 31일 오전 0시 30분 (#906 리뷰)
function koreanDeadline(date: Date): string {
  const parts = seoulHourMinute.formatToParts(date);
  const hour = Number(parts.find((part) => part.type === "hour")?.value);
  const minute = Number(parts.find((part) => part.type === "minute")?.value);
  const clock = `${hour < 12 ? "오전" : "오후"} ${hour > 12 ? hour - 12 : hour}시${minute ? ` ${minute}분` : ""}`;
  return `${koreanDate.format(date)} ${clock}`;
}

// 복구 창의 날짜 안내. 한국 시간으로 보여 주고, 날짜가 없거나 읽을 수 없으면 빈 문자열이다 (#904)
export function restoreDatesText(dates: RestoreDates | null): string {
  if (!dates) return "";
  const from = new Date(dates.withdrawnAt);
  const until = new Date(dates.restoreDeadline);
  if (Number.isNaN(from.getTime()) || Number.isNaN(until.getTime())) return "";
  return `${koreanDate.format(from)}에 탈퇴를 신청했어요. ${koreanDeadline(until)}까지 복구할 수 있어요.`;
}
