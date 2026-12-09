import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

// 회원이 고를 수 있는 문의 유형 (#956-R1·R6)
export const INQUIRY_CATEGORIES = [
  ["SERVICE", "서비스 이용"],
  ["BUG", "오류 제보"],
  ["ACCOUNT", "계정·로그인"],
  ["LOCATION_WITHDRAWAL", "위치정보 동의 철회"],
  ["ETC", "기타"],
] as const;

export type InquiryCategory = (typeof INQUIRY_CATEGORIES)[number][0];

// 회원에게 위치 철회 접수를 여는지. 서버 스위치(PAWMENTO_INQUIRY_LOCATION_WITHDRAWAL_ENABLED)는 위치 동의 확인과
// 저장 위치 삭제 처리기가 배포 환경에서 동작하는 것을 확인한 뒤 켠다. 그때 이 값도 true로 바꾼다.
// 꺼져 있는 동안에는 일반 문의와 약관의 문의 이메일로 요청을 받는다 (PR #1097).
export const LOCATION_WITHDRAWAL_OPEN = false;

// 회원 문의 화면의 유형 목록. 접수를 열기 전에는 위치 철회를 고를 수 없다. 내 문의 내역의 유형 이름은 INQUIRY_CATEGORIES로 읽는다
export function memberInquiryCategories(open: boolean = LOCATION_WITHDRAWAL_OPEN) {
  return INQUIRY_CATEGORIES.filter(([value]) => open || value !== "LOCATION_WITHDRAWAL");
}
export type InquiryStatus = "WAITING" | "ANSWERED" | "CLOSED";

export const INQUIRY_TITLE_MAX = 100;
export const INQUIRY_CONTENT_MAX = 2000;

const CATEGORY_LABELS: Record<string, string> = Object.fromEntries(INQUIRY_CATEGORIES);

// 위치 철회 문의는 제목을 채워 두고 내용은 비워도 보낼 수 있다. 철회를 동의보다 어렵게 만들지 않기 위해서다 (#956-R6)
export const LOCATION_WITHDRAWAL_TITLE = "위치정보 동의 철회 요청";
// 전용 접수를 연 뒤 `/inquiry?category=location`에서 위치 철회 유형을 미리 선택한다.
export const LOCATION_WITHDRAWAL_QUERY = "location";
// 위치 철회 문의의 접수일부터 처리 기한까지의 일수 (#956-R6)
export const LOCATION_WITHDRAWAL_DAYS = 10;

export function isLocationWithdrawal(category: InquiryCategory) {
  return category === "LOCATION_WITHDRAWAL";
}

// 유형을 바꿀 때의 제목. 위치 철회로 바꾸면 빈 제목을 채우고, 다른 유형으로 바꾸면 채워 둔 제목만 비운다
export function titleForCategory(category: InquiryCategory, title: string) {
  if (isLocationWithdrawal(category)) return title.trim() ? title : LOCATION_WITHDRAWAL_TITLE;
  return title === LOCATION_WITHDRAWAL_TITLE ? "" : title;
}

export const INQUIRY_STATUS_LABELS: Record<InquiryStatus, string> = {
  WAITING: "답변 대기",
  ANSWERED: "답변 완료",
  CLOSED: "답변 없이 종료",
};

// 서버가 #956-R2에서 정한 종료 안내
export const CLOSED_INQUIRY_NOTICE = "탈퇴 처리 중이라 답변 없이 종료된 문의예요. 필요하면 다시 문의해 주세요.";

export function inquiryCategoryLabel(category: string) {
  return CATEGORY_LABELS[category] ?? "기타";
}

// 서버와 같은 기준이다. 앞뒤 공백을 지우고(trim) 코드 포인트로 센다
export function inquiryLength(value: string) {
  return [...value.trim()].length;
}

/** eraseStoredLocations는 위치 철회 문의에서만 보낸다 (#956-R6) */
export type InquiryDraft = { category: InquiryCategory; title: string; content: string; eraseStoredLocations?: boolean };

// 보내기 전에 서버와 같은 규칙으로 본다. 틀리면 문구를, 맞으면 null을 돌려준다.
// 위치 철회 문의는 내용이 0~2,000자다 (#956-R6)
export function inquiryDraftProblem({ category, title, content }: InquiryDraft): string | null {
  const titleLength = inquiryLength(title);
  if (titleLength < 1 || titleLength > INQUIRY_TITLE_MAX) return "제목은 1~100자로 입력해 주세요.";
  const contentLength = inquiryLength(content);
  if (isLocationWithdrawal(category))
    return contentLength > INQUIRY_CONTENT_MAX ? "내용은 2,000자까지 입력해 주세요." : null;
  if (contentLength < 1 || contentLength > INQUIRY_CONTENT_MAX) return "내용은 1~2,000자로 입력해 주세요.";
  return null;
}

// 서버에 보내는 본문. 위치 철회만 eraseStoredLocations를 싣는다. 다른 유형에 실으면 서버가 400으로 거절한다 (#956-R6)
export function inquiryRequestBody(draft: InquiryDraft) {
  const body = { category: draft.category, title: draft.title.trim(), content: draft.content.trim() };
  return isLocationWithdrawal(draft.category)
    ? { ...body, eraseStoredLocations: draft.eraseStoredLocations === true }
    : body;
}

export type InquiryFailure = { kind: "login-required" } | { kind: "message"; message: string };

// 401은 로그인 안내로 보내고, 서버가 알려 준 입력 오류(400)는 그 문구를 보인다. 나머지는 다시 보내기를 안내한다 (#956-S6)
export function inquiryFailure(cause: unknown, fallback: string): InquiryFailure {
  if (cause instanceof ApplicationError) {
    if (cause.code === "UNAUTHORIZED") return { kind: "login-required" };
    const status = "status" in cause ? cause.status : undefined;
    if (status === 400 && cause.message) return { kind: "message", message: cause.message };
  }
  return { kind: "message", message: fallback };
}

const kst = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

// 보낸 시각과 답변 시각은 한국 시간으로 보인다
export function formatInquiryTime(iso: string) {
  const parts = Object.fromEntries(kst.formatToParts(new Date(iso)).map(({ type, value }) => [type, value]));
  return `${parts.year}.${parts.month}.${parts.day} ${parts.hour}:${parts.minute}`;
}
