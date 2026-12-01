import { stripDiaryText } from "./diaryWriteView.ts";
import type { DiaryDraft } from "./diaryWriteView.ts";
import type { DiaryReadEntry } from "../types/DiaryRead.ts";
export type DiarySubmission = { petId: string; accountId: string; diaryId?: string; version?: number; draft: DiaryDraft; ids: string[]; knownDiaryIds?: string[] };
export function submissionFlow(path: string) { return /^\/pets\/[1-9]\d*\/diary(?:\/|$)/.exec(path)?.[0].replace(/\/$/, "") ?? path; }
export function hasSubmissionContent(record: DiaryReadEntry, submitted: DiarySubmission) {
  return record.petId === submitted.petId && record.createdBy === submitted.accountId
    && record.title === stripDiaryText(submitted.draft.title) && record.content === stripDiaryText(submitted.draft.content) && record.recordedDate === submitted.draft.recordedDate
    && JSON.stringify(record.attachments.map(a => a.assetId)) === JSON.stringify(submitted.ids);
}
export function matchesSubmission(record: DiaryReadEntry, submitted: DiarySubmission) {
  if (!hasSubmissionContent(record, submitted)) return false;
  if (submitted.diaryId) return record.diaryId === submitted.diaryId && submitted.version !== undefined && record.version > submitted.version;
  // 본문만 같은 POST 후보는 구별할 요청 식별자가 없다. 첨부 없는 생성은 불명확을 유지한다.
  return submitted.ids.length > 0 && !submitted.knownDiaryIds?.includes(record.diaryId);
}
