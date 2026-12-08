import type { DiaryLocationCandidate, DiaryLocationInput } from "../types/DiaryLocation.ts";

/** 작성 화면의 사진 위치 자동 연결(#678-R4·R5). 화면 진입 판단만 하며 서버의 동의·권한 검사를 대신하지 않는다 */

/** 새 일기에서 장소를 아직 고르지 않았고, 위치정보에 동의한 회원이 위치가 남은 사진을 올렸으면 사진 위치를 기본으로 쓴다.
 * ✕(NONE)나 지도 선택(MANUAL)을 한 뒤에는 value가 있으므로 사진을 더 올려도 자동으로 켜지지 않는다. 수정 화면은 저장된 위치를 따른다 */
export function photoAutoDefault(input: { creating: boolean; value: DiaryLocationInput | undefined; consented: boolean; hasLocationPhoto: boolean }) {
  return input.creating && input.value === undefined && input.consented && input.hasLocationPhoto;
}

/** 저장 요청에 담을 위치. 자동 연결은 서버가 확인한 후보가 있을 때만 AUTO로 보낸다. 후보가 없으면(GPS 없는 사진) 위치를 생략한다 */
export function submittedLocation(value: DiaryLocationInput | undefined, autoDefault: boolean, candidate: DiaryLocationCandidate | undefined): DiaryLocationInput | undefined {
  if (value) return value;
  return autoDefault && candidate ? { mode: "AUTO" } : undefined;
}

// 첨부 조합이 바뀌거나 다른 후보가 확인되면 이전 위치 공유 체크를 재사용하지 않는다.
export function diaryShareLocationKey(location: DiaryLocationInput | undefined,
  candidate: DiaryLocationCandidate | undefined, attachmentRevision: number): string | undefined {
  if (location?.mode === "MANUAL")
    return JSON.stringify(["MANUAL", location.latitude, location.longitude, location.placeName]);
  if (location?.mode === "AUTO" && candidate)
    return JSON.stringify(["AUTO", attachmentRevision, candidate.sourceAssetId,
      candidate.latitude, candidate.longitude, candidate.placeName]);
}

/** 저장 응답이 유실됐을 때 결과를 맞춰 볼 사진 후보. AUTO로 보냈거나, 수정 화면에서 첨부가 바뀌어 서버가 AUTO 위치를 다시 계산하면
 * 이 후보와 저장된 위치를 비교한다. 담지 않으면 실제로 저장됐어도 일치하는 기록을 찾지 못해 다시 저장하면 일기가 중복될 수 있다(#716 리뷰) */
export function submissionAutomaticCandidate(sent: DiaryLocationInput | undefined, recomputesAuto: boolean, candidate: DiaryLocationCandidate | undefined) {
  return sent?.mode === "AUTO" || (!sent && recomputesAuto) ? candidate : undefined;
}

/** 위치정보에 동의하기 전에 올려 위치가 지워진 사진이 남아 있는지. 동의한 뒤에도 그 사진으로는 위치를 쓸 수 없어 다시 추가하라고 안내한다(#716 리뷰) */
export function hasPhotoWithoutLocation(items: { type: string; removed?: boolean; existing?: unknown; useLocation?: boolean }[]) {
  return items.some(item => !item.removed && item.type === "IMAGE" && !item.existing && item.useLocation !== true);
}

/** 마지막으로 확인한 사진 후보. 첨부 조합이 같을 때만 쓴다. 늦은 응답이나 다른 조합의 후보로 지도를 시작하지 않는다(#678-S5) */
export type PhotoCandidateMemory = { ids: string; candidate: NonNullable<DiaryLocationCandidate> } | null;
export function rememberPhotoCandidate(memory: PhotoCandidateMemory, ids: string[], candidate: DiaryLocationCandidate | undefined): PhotoCandidateMemory {
  if (!candidate) return memory;
  const key = JSON.stringify(ids);
  return memory?.ids === key && memory.candidate === candidate ? memory : { ids: key, candidate };
}
export function photoCandidateFor(memory: PhotoCandidateMemory, ids: string[]) {
  return memory?.ids === JSON.stringify(ids) ? memory.candidate : null;
}

/** 지도 선택 창의 시작점. 고른 위치가 있으면 그곳, 없으면 이 첨부 조합의 사진 위치, 둘 다 없으면 지도의 기본 위치(null)다 */
export function locationPickerStart(point: { latitude: number; longitude: number; placeName: string | null } | null, photo: NonNullable<DiaryLocationCandidate> | null) {
  if (point) return point;
  return photo ? { latitude: photo.latitude, longitude: photo.longitude, placeName: photo.placeName } : null;
}

/** "지도에서 위치 붙이기"나 "사진 위치 사용"을 누를 때 할 일(#678-S6). 동의 회원은 지도를 연다. 미동의 회원은 동의 시트를 먼저 띄우고,
 * "다음에 할게요"를 누른 작성 화면에서는 시트를 다시 띄우지 않지만 지도도 열지 않는다. 동의 없이 MANUAL·AUTO 위치를 고르면 서버
 * 동의 확인이 꺼진 동안 그대로 저장될 수 있기 때문이다. 위치 없이 기록하는 것은 막지 않는다 */
export type LocationPickStep = "open" | "ask" | "blocked";
export type LocationPickPurpose = "pick" | "auto";
export function locationPickStep(consentRequired: boolean, dismissed: boolean): LocationPickStep {
  if (!consentRequired) return "open";
  return dismissed ? "blocked" : "ask";
}

/** 사진 위치 후보를 서버에 물을지. 미동의 회원은 묻지 않는다. 서버 동의 확인이 꺼진 동안에도 다른 사진의 좌표가 미리보기에 오지 않게 하고,
 * 동의하면(계정을 다시 불러오면) 그때의 첨부 조합으로 묻는다. 새 일기의 사진 위치 기본값(autoDefault)은 이미 동의 회원만이다(#716 리뷰) */
export function photoCandidateLookup({ checkAuto, autoDefault, consentRequired }: { checkAuto: boolean; autoDefault: boolean; consentRequired: boolean }) {
  return !consentRequired && (checkAuto || autoDefault);
}

/** 이 저장이 위치를 새로 저장하거나 서버가 다시 계산하게 하는지. AUTO·MANUAL을 보내거나, 위치는 그대로 두고 저장된 AUTO 일기의
 * 첨부만 바꿔 서버가 남은 사진으로 대표 위치를 다시 고르면 true다. NONE이나, 위치와 첨부를 그대로 둔 저장은 false다.
 * 작성 화면은 true인 저장을 보내기 직전에 서버의 지금 동의 상태를 다시 읽고, 미동의면 동의를 받거나 위치를 빼야 저장한다.
 * 위치를 고른 뒤 다른 기기에서 철회했어도 서버 동의 확인이 꺼진 동안 위치가 저장되지 않게 한다(#716 리뷰) */
export function savesLocation({ sent, savedMode, attachmentsChanged }: {
  sent: DiaryLocationInput | undefined; savedMode: string | undefined; attachmentsChanged: boolean;
}) {
  if (sent) return sent.mode !== "NONE";
  return savedMode === "AUTO" && attachmentsChanged;
}

/** 저장 직전에 서버에서 읽은 동의 확인 결과. 응답의 회원이 초안을 쓴 회원과 다르거나 응답이 없으면 "other-member"다 */
export type LocationConsentCheck = "consented" | "required" | "other-member";

/** 위치를 저장하는 제출. 위치가 실리면 보내기 직전에 동의를 확인하고, 그 확인을 기다리는 동안 작성 화면을 떠났거나
 * "저장하지 않고 나가기"를 확정했으면(active가 false) 입력(본문·첨부·위치)이 바뀌었으면, 확인한 회원이 초안을 쓴 회원이 아니면
 * 처음 누른 값으로 보내지 않고 버린다. 작성 화면은 이 동안 편집과 다시 저장도 잠근다.
 * save는 "sent"일 때만 부른다. inputKey와 active는 지금 상태를 읽는다(#716 리뷰) */
export async function saveAfterLocationCheck<T>({ withLocation, consentNow, inputKey, active, save }: {
  withLocation: boolean; consentNow: () => Promise<LocationConsentCheck>; inputKey: () => string; active: () => boolean; save: () => Promise<T>;
}): Promise<"sent" | "consent" | "changed" | "cancelled" | "account"> {
  if (withLocation) {
    const before = inputKey();
    const check = await consentNow();
    if (!active()) return "cancelled";
    if (check === "other-member") return "account";
    if (inputKey() !== before) return "changed";
    if (check === "required") return "consent";
  }
  await save();
  return "sent";
}
