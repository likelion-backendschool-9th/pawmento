import { stripDiaryText } from "./diaryWriteView.ts";
import type { DiaryDraft } from "./diaryWriteView.ts";
import type { DiaryReadEntry } from "../types/DiaryRead.ts";
import type { DiaryLocation, DiaryLocationCandidate, DiaryLocationInput } from "../types/DiaryLocation.ts";
export type DiarySubmission = { location?: DiaryLocationInput; previousLocation?: DiaryLocation | null; attachmentsChanged?: boolean; automaticCandidate?: DiaryLocationCandidate; petId: string; accountId: string; diaryId?: string; version?: number; draft: DiaryDraft; ids: string[]; knownDiaryIds?: string[] };
export function submissionFlow(path: string) { return /^\/pets\/[1-9]\d*\/diary(?:\/|$)/.exec(path)?.[0].replace(/\/$/, "") ?? path; }
export function hasSubmissionContent(record: DiaryReadEntry, submitted: DiarySubmission) {
  return record.petId === submitted.petId && record.createdBy === submitted.accountId
    && record.title === stripDiaryText(submitted.draft.title) && record.content === stripDiaryText(submitted.draft.content) && record.recordedDate === submitted.draft.recordedDate
    && JSON.stringify(record.attachments.map(a => a.assetId)) === JSON.stringify(submitted.ids);
}
export function matchesSubmission(record: DiaryReadEntry, submitted: DiarySubmission) {
  if (!hasSubmissionContent(record, submitted) || !matchesLocation(record.location, submitted)) return false;
  if (submitted.diaryId) return record.diaryId === submitted.diaryId && submitted.version !== undefined && record.version > submitted.version;
  // 본문만 같은 POST 후보는 구별할 요청 식별자가 없다. 첨부 없는 생성은 불명확을 유지한다.
  return submitted.ids.length > 0 && !submitted.knownDiaryIds?.includes(record.diaryId);
}

function matchesAutomatic(actual: DiaryLocation, candidate: DiaryLocationCandidate | undefined) {
  // undefinedは未確認。候補なし(null)や0度と混同しない。住所は候補APIにはないサーバー決定値。
  return actual.mode === "AUTO" && candidate !== undefined
    && actual.sourceAssetId === (candidate?.sourceAssetId ?? null)
    && actual.latitude === (candidate?.latitude ?? null) && actual.longitude === (candidate?.longitude ?? null);
}
function matchesLocation(actual: DiaryLocation | null, submitted: DiarySubmission) {
  if (!actual) return false;
  const requested = submitted.location;
  if (requested) {
    if (actual.mode !== requested.mode) return false;
    if (requested.mode === "NONE") return true;
    if (requested.mode === "AUTO") return matchesAutomatic(actual, submitted.automaticCandidate);
    return actual.latitude === requested.latitude && actual.longitude === requested.longitude
      && actual.placeName === (requested.placeName == null ? null : stripDiaryText(requested.placeName) || null);
  }
  if (!submitted.diaryId) return actual.mode === "NONE";
  const previous = submitted.previousLocation;
  if (!previous) return false;
  // AUTOで添付が変わればサーバー再計算。候補の証拠なしに以前の位置やモードだけで成功としない。
  if (previous.mode === "AUTO" && submitted.attachmentsChanged !== false) return matchesAutomatic(actual, submitted.automaticCandidate);
  return actual.mode === previous.mode && actual.latitude === previous.latitude && actual.longitude === previous.longitude
    && actual.placeName === previous.placeName && actual.sourceAssetId === previous.sourceAssetId;
}
