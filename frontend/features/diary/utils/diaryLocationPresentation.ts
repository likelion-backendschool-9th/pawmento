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
  // 새 후보에는 서버가 보관한 사진 주소를 쓴다(#678-R3). 저장된 AUTO와 같은 사진이면 저장된 이름을 그대로 쓴다
  if (candidate) return { latitude: candidate.latitude, longitude: candidate.longitude, placeName: unchanged ? previous?.placeName ?? null : candidate.placeName ?? null };
  if (unchanged && previous?.latitude != null && previous.longitude != null)
    return { latitude: previous.latitude, longitude: previous.longitude, placeName: previous.placeName };
  return null;
}

export function compactDiaryLocationView({ point, mode, showAuto, auto }: {
  point: ReturnType<typeof diaryLocationPresentation>;
  mode?: DiaryLocation["mode"];
  showAuto: boolean;
  auto: { loading: boolean; error?: string; candidate?: DiaryLocationCandidate };
}) {
  if (point) return {
    label: point.placeName || (mode === "AUTO" ? "사진의 촬영 위치" : "지도에서 고른 위치"),
    canClear: true,
  };
  const label = showAuto && auto.loading ? "사진 위치를 확인하고 있어요"
    : showAuto && auto.error ? "사진 위치를 확인하지 못했어요"
    : showAuto && auto.candidate === null ? "사진에 촬영 위치가 없어요"
    : "지도에서 위치 붙이기";
  return { label, canClear: false };
}
