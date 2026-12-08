import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

// 회원이 고를 수 있는 문의 유형 (#956-R1). 위치 철회는 5단계에서 더한다 (#956 작업 순서 2)
export const INQUIRY_CATEGORIES = [
  ["SERVICE", "서비스 이용"],
  ["BUG", "오류 제보"],
  ["ACCOUNT", "계정·로그인"],
  ["ETC", "기타"],
] as const;

export type InquiryCategory = (typeof INQUIRY_CATEGORIES)[number][0];
export type InquiryStatus = "WAITING" | "ANSWERED" | "CLOSED";

export const INQUIRY_TITLE_MAX = 100;
export const INQUIRY_CONTENT_MAX = 2000;

const CATEGORY_LABELS: Record<string, string> = {
  ...Object.fromEntries(INQUIRY_CATEGORIES),
  LOCATION_WITHDRAWAL: "위치정보 동의 철회",
};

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

export type InquiryDraft = { category: InquiryCategory; title: string; content: string };

// 보내기 전에 서버와 같은 규칙으로 본다. 틀리면 문구를, 맞으면 null을 돌려준다
export function inquiryDraftProblem({ title, content }: InquiryDraft): string | null {
  const titleLength = inquiryLength(title);
  if (titleLength < 1 || titleLength > INQUIRY_TITLE_MAX) return "제목은 1~100자로 입력해 주세요.";
  const contentLength = inquiryLength(content);
  if (contentLength < 1 || contentLength > INQUIRY_CONTENT_MAX) return "내용은 1~2,000자로 입력해 주세요.";
  return null;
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
