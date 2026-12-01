import { stripDiaryText } from "./diaryWriteView.ts";
import type { DiaryDraft } from "./diaryWriteView.ts";
import type { DiaryReadEntry } from "../types/DiaryRead.ts";
export type DiarySubmission = { petId: string; accountId: string; diaryId?: string; version?: number; draft: DiaryDraft; ids: string[] };
export function submissionFlow(path: string) { return /^\/pets\/[1-9]\d*\/diary(?:\/|$)/.exec(path)?.[0].replace(/\/$/, "") ?? path; }
export function matchesSubmission(record: DiaryReadEntry, submitted: DiarySubmission) {
  return record.petId === submitted.petId && record.createdBy === submitted.accountId && (!submitted.diaryId || record.diaryId === submitted.diaryId)
    && (submitted.version === undefined || record.version > submitted.version)
    && record.title === stripDiaryText(submitted.draft.title) && record.content === stripDiaryText(submitted.draft.content) && record.recordedDate === submitted.draft.recordedDate
    && JSON.stringify(record.attachments.map(a => a.assetId)) === JSON.stringify(submitted.ids);
}
