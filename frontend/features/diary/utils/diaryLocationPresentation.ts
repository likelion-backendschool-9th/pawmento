import type { DiaryLocation, DiaryLocationInput, DiaryLocationCandidate } from "../types/DiaryLocation.ts";

/** 후보 갱신 중에는 저장된 AUTO를 현재 위치인 것처럼 제시하지 않는다. */
export function diaryLocationPresentation(previous: DiaryLocation | null | undefined,
  value: DiaryLocationInput | undefined, candidate: DiaryLocationCandidate | undefined, attachmentsChanged: boolean) {
  const effective = value ?? previous;
  if (!effective || effective.mode === "NONE") return null;
  if (effective.mode === "MANUAL") return effective.latitude == null || effective.longitude == null ? null
    : { latitude: effective.latitude, longitude: effective.longitude, placeName: effective.placeName ?? null };
  const unchanged = previous?.mode === "AUTO" && (
    (value === undefined && !attachmentsChanged && candidate === undefined) ||
    (candidate && candidate.sourceAssetId === previous.sourceAssetId &&
      candidate.latitude === previous.latitude && candidate.longitude === previous.longitude));
  if (candidate) return { latitude: candidate.latitude, longitude: candidate.longitude, placeName: unchanged ? previous?.placeName ?? null : null };
  if (unchanged && previous?.latitude != null && previous.longitude != null)
    return { latitude: previous.latitude, longitude: previous.longitude, placeName: previous.placeName };
  return null;
}
