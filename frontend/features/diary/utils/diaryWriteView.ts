import { isCalendarDate } from "../../../lib/calendar.ts";
import type { DiaryReadEntry } from "../types/DiaryRead.ts";

export type DiaryDraft = { title: string; content: string; recordedDate: string };
export function diaryWriteRoute(path: string) {
  const match = /^\/pets\/([1-9]\d*)\/diary\/(new|([1-9]\d*)\/edit)$/.exec(path);
  return match ? { petId: match[1], diaryId: match[3] } : null;
}
export function diaryActions(accountId: string, owner: boolean, record: DiaryReadEntry) {
  const own = accountId === record.createdBy;
  return { edit: own, delete: own || owner };
}
export function diaryDraftError(draft: DiaryDraft, currentDate: string, hasAttachments: boolean) {
  if (!draft.title.trim() || [...draft.title.trim()].length > 100 || /[\p{Cc}\p{Cs}\u2028\u2029]/u.test(draft.title)) return "제목을 100자 이내의 한 줄로 입력해 주세요.";
  if (!draft.content.trim() && !hasAttachments) return "우리의 이야기를 남겨 주세요.";
  if (draft.content.trim().length > 3000) return "이야기는 3,000자 이내로 남겨 주세요.";
  if (!isCalendarDate(draft.recordedDate) || draft.recordedDate > currentDate) return "기억하고 싶은 날짜를 오늘 또는 이전 날짜로 선택해 주세요.";
  return "";
}
