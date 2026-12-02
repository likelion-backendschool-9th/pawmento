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
/** 서버 String.strip의 공백 집합으로 길이만 안내한다. 입력 원문은 자르지 않는다. */
export function stripDiaryText(value: string) {
  return value.replace(/^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+$/g, "");
}
export function diaryTitleLength(value: string) { return [...stripDiaryText(value)].length; }
export function diaryDraftError(draft: DiaryDraft, currentDate: string, hasAttachments: boolean) {
  if (diaryTitleLength(draft.title) === 0 || diaryTitleLength(draft.title) > 100 || /[\p{Cc}\p{Cs}\u2028\u2029]/u.test(draft.title)) return "제목을 100자 이내의 한 줄로 입력해 주세요.";
  if (!draft.content.trim() && !hasAttachments) return "우리의 이야기를 남겨 주세요.";
  if (draft.content.trim().length > 3000) return "이야기는 3,000자 이내로 남겨 주세요.";
  if (!isCalendarDate(draft.recordedDate) || draft.recordedDate > currentDate) return "기억하고 싶은 날짜를 오늘 또는 이전 날짜로 선택해 주세요.";
  return "";
}

export function canRetryAttachmentConflict(original: DiaryReadEntry, latest: DiaryReadEntry, accountId: string) {
  return latest.diaryId === original.diaryId && latest.petId === original.petId && latest.createdBy === accountId && original.createdBy === accountId && latest.version === original.version;
}
