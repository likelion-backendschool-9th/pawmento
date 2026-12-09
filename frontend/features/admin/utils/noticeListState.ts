import type { AdminNoticeDraft } from "../types/adminNotice.ts";
import { parseInquiryId, parseInquiryPage } from "./inquiryListState.ts";

export const NOTICE_TITLE_MAX = 100;
export const NOTICE_BODY_MAX = 3000;
export const noticeTitleError = "제목은 1~100자로 입력해 주세요.";
export const noticeBodyError = "내용은 1~3,000자로 입력해 주세요.";
export const noticeCharacterError = "쓸 수 없는 문자가 있어요.";

// 주소의 페이지와 고른 공지를 읽는다. 페이지 한도는 문의 관리와 같고, 잘못된 page는 1페이지다 (#1065-R6)
export function readNoticeSearch(search: URLSearchParams): { page: number; noticeId: number | null } {
  return { page: parseInquiryPage(search.get("page")), noticeId: parseInquiryId(search.get("notice")) };
}

// 데모(`/admin-preview?view=notices&…`)와 실제(`/admin/notices?…`)가 같은 주소 형식을 쓴다. 1페이지는 뺀다
export function noticeSearch({ page = 1, noticeId }: { page?: number; noticeId?: number } = {}) {
  const query = new URLSearchParams();
  if (page > 1) query.set("page", String(page));
  if (noticeId) query.set("notice", String(noticeId));
  return query;
}

export function noticeLength(input: string) {
  return [...input.trim()].length;
}

// NUL과 짝이 없는 서로게이트는 서버가 저장하지 않는다 (#1065-R1)
const unpairedSurrogate = /[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/;

function check(input: string, max: number, message: string) {
  const length = noticeLength(input);
  if (length < 1 || length > max) return message;
  const text = input.trim();
  return text.includes("\u0000") || unpairedSurrogate.test(text) ? noticeCharacterError : null;
}

// 서버(NoticeText)와 같은 순서로 확인한다. 앞뒤 공백을 지운 코드 포인트 길이, 그다음 쓸 수 없는 문자다 (#1065-R1·R6)
export function checkNoticeDraft({ title, body }: AdminNoticeDraft):
  { ok: true; draft: AdminNoticeDraft } | { ok: false; title: string | null; body: string | null } {
  const titleError = check(title, NOTICE_TITLE_MAX, noticeTitleError);
  const bodyError = check(body, NOTICE_BODY_MAX, noticeBodyError);
  if (titleError || bodyError) return { ok: false, title: titleError, body: bodyError };
  return { ok: true, draft: { title: title.trim(), body: body.trim() } };
}

// 서버의 400 문구를 맞는 입력칸 아래에 둔다. 어느 칸인지 모르는 문구는 양식 아래에 보인다 (#1065-R6)
export function noticeErrorField(message: string): "title" | "body" | null {
  if (message.startsWith("제목")) return "title";
  if (message.startsWith("내용")) return "body";
  return null;
}
