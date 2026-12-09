import type { AccountSuspension, SessionSource } from "../../member/types/account.ts";

const kst = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
});

// 끝나는 시각을 한국 시간 `2026.12.16 14:00`으로 보인다. 정지 메일·거절 안내와 같은 형식이다 (#1017-R3·R7)
export function formatSuspensionEnd(iso: string) {
  const parts = Object.fromEntries(kst.formatToParts(new Date(iso)).map(({ type, value }) => [type, value]));
  return `${parts.year}.${parts.month}.${parts.day} ${parts.hour}:${parts.minute}`;
}

// 마이페이지 ‘이용 제한 중’ 카드에 보일 내용 (#1017-R7). 정지 중이 아니면 null이고 카드를 그리지 않는다.
// 끝나는 시각이 지난 값은 다음 회원 정보 조회에서 사라지지만, 그 전에도 지난 정지는 보이지 않는다
export function suspensionNotice(suspension: AccountSuspension | undefined, now: Date = new Date()) {
  if (!suspension || Date.parse(suspension.endsAt) <= now.getTime()) return null;
  return {
    reason: suspension.reason,
    endsAt: formatSuspensionEnd(suspension.endsAt),
    blocked: "커뮤니티 글·댓글 쓰기와 고치기, 좋아요, 신고",
    allowed: "로그인, 글 읽기, 내 기록 보기와 쓰기, 문의하기",
  };
}

// 설정에 들어올 때 서버 세션이면 회원 정보를 다시 읽는다. 앱을 연 뒤 정지되거나 해제돼도 카드가 지금 상태를 따른다 (PR #1055 리뷰).
// 데모는 정지가 없으므로 부르지 않는다. 다시 읽기가 실패하면 받아 둔 회원 정보로 그대로 보인다
export function reloadSuspensionOnSettings(source: SessionSource, reloadAccount: () => Promise<void>) {
  if (source !== "http") return Promise.resolve();
  return reloadAccount().catch(() => undefined);
}
