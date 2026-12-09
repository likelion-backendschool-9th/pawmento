import test from "node:test";
import assert from "node:assert/strict";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { createDiaryLocationApi, diaryLocationFailure } from "../features/diary/api/diaryLocationApi.ts";
import { diaryWriteFailure } from "../features/diary/api/diaryWriteApi.ts";
import { compactDiaryLocationView, diaryLocationPresentation } from "../features/diary/utils/diaryLocationPresentation.ts";
import { locationPickStep, saveAfterLocationCheck, hasPhotoWithoutLocation, photoCandidateLookup, savesLocation, locationPickerStart, photoAutoDefault, photoCandidateFor, rememberPhotoCandidate, submissionAutomaticCandidate, submittedLocation } from "../features/diary/utils/photoAutoLocation.ts";
import { matchesSubmission } from "../features/diary/utils/submissionCheck.ts";
import { createUnsavedChangesGuard } from "../lib/unsavedChanges.ts";

// 시나리오는 docs/diary/photo-location-auto.md(#678)의 작성 화면에 있다. 이슈 #704

const candidate = { sourceAssetId: "81", latitude: 37.5666, longitude: 126.9784, placeName: "서울 중구 태평로1가" };

test("#678-S4 동의 회원의 새 일기는 사진 위치를 주소와 함께 AUTO로 저장하고, ✕·지도 선택·수정 화면의 위치는 덮지 않는다", async () => {
  const base = { creating: true, value: undefined, consented: true, hasLocationPhoto: true };
  assert.equal(photoAutoDefault(base), true);
  assert.deepEqual(submittedLocation(undefined, true, candidate), { mode: "AUTO" });
  assert.equal(submittedLocation(undefined, true, null), undefined, "GPS 없는 사진은 위치를 생략");
  assert.equal(submittedLocation(undefined, true, undefined), undefined, "확인 전에는 AUTO로 보내지 않음");
  // 저장 응답이 유실돼도 자동 AUTO로 저장된 일기를 찾아 다시 저장하지 않는다(#716 리뷰)
  const sent = submittedLocation(undefined, true, candidate);
  const submitted = { petId: "7", accountId: "1", draft: { title: "산책", content: "", recordedDate: "2026-12-05" }, ids: ["81"], knownDiaryIds: [], location: sent, automaticCandidate: submissionAutomaticCandidate(sent, false, candidate) };
  const saved = { diaryId: "9", petId: "7", createdBy: "1", title: "산책", content: "", recordedDate: "2026-12-05", attachments: [{ assetId: "81" }], location: { mode: "AUTO", latitude: 37.5666, longitude: 126.9784, placeName: "서울 중구 태평로1가", sourceAssetId: "81" } };
  assert.equal(matchesSubmission(saved as never, submitted), true, "응답 유실 뒤 저장된 AUTO 일기와 일치");
  assert.equal(submissionAutomaticCandidate({ mode: "NONE" }, true, candidate), undefined, "AUTO가 아니면 후보를 담지 않음");
  assert.equal(submissionAutomaticCandidate(undefined, true, candidate), candidate, "수정 화면에서 서버가 AUTO를 다시 계산하는 경우");
  assert.deepEqual(diaryLocationPresentation(undefined, { mode: "AUTO" }, candidate, true), { latitude: 37.5666, longitude: 126.9784, placeName: "서울 중구 태평로1가" });
  assert.equal(diaryLocationPresentation(undefined, { mode: "AUTO" }, { ...candidate, placeName: null }, true)?.placeName, null, "주소가 없으면 화면이 '사진의 촬영 위치'로 보임");

  const manual = { mode: "MANUAL" as const, latitude: 36, longitude: 128, placeName: "공원" };
  for (const value of [{ mode: "NONE" as const }, manual]) {
    assert.equal(photoAutoDefault({ ...base, value }), false, `${value.mode} 뒤에는 사진을 더 올려도 자동으로 켜지지 않음`);
    assert.deepEqual(submittedLocation(value, false, candidate), value);
  }
  assert.equal(photoAutoDefault({ ...base, creating: false }), false, "수정 화면은 저장된 위치를 따름");
  assert.equal(photoAutoDefault({ ...base, consented: false }), false, "미동의 회원");
  assert.equal(photoAutoDefault({ ...base, hasLocationPhoto: false }), false, "위치를 남긴 사진이 없음");

  // 후보 응답의 주소: 스위치가 꺼지면 필드가 없고, 있으면 문자열이나 null만 받는다
  let dto: unknown = { sourceAssetId: 81, latitude: 37.5666, longitude: 126.9784, placeName: " 서울 중구 태평로1가 " };
  const api = createDiaryLocationApi(createApiClient({ fetch: async () => Response.json(dto) }));
  assert.deepEqual(await api.candidate({ petId: "7", attachmentIds: ["81"] }), candidate);
  dto = { sourceAssetId: 81, latitude: 37.5666, longitude: 126.9784 };
  assert.equal((await api.candidate({ petId: "7", attachmentIds: ["81"] }))?.placeName, null);
  for (const placeName of [3, "", "가".repeat(256)]) {
    dto = { sourceAssetId: 81, latitude: 37.5666, longitude: 126.9784, placeName };
    await assert.rejects(api.candidate({ petId: "7", attachmentIds: ["81"] }), { code: "INVALID_RESPONSE" });
  }
});

test("#678-S5 지도 선택 창은 같은 첨부 조합의 사진 위치에서 시작하고, 다른 조합의 후보는 쓰지 않는다", () => {
  let memory = rememberPhotoCandidate(null, ["81"], candidate);
  assert.deepEqual(locationPickerStart(null, photoCandidateFor(memory, ["81"])), { latitude: 37.5666, longitude: 126.9784, placeName: "서울 중구 태평로1가" }, "✕ 뒤에도 사진 위치에서 시작");
  assert.equal(photoCandidateFor(memory, ["81", "82"]), null, "첨부를 바꾸면 이전 후보로 시작하지 않음");
  assert.equal(locationPickerStart(null, null), null, "후보가 없으면 지도의 기본 위치");
  const picked = { latitude: 36, longitude: 128, placeName: "공원" };
  assert.equal(locationPickerStart(picked, candidate), picked, "고른 위치가 있으면 그곳에서 시작");
  assert.equal(rememberPhotoCandidate(memory, ["81"], undefined), memory, "확인 중에는 기억을 지우지 않음");
  memory = rememberPhotoCandidate(memory, ["82"], { ...candidate, sourceAssetId: "82" });
  assert.equal(photoCandidateFor(memory, ["81"]), null);
});

test("#678-S6 미동의 회원은 위치를 붙이거나 사진 위치를 쓸 때만 동의 시트를 보고, 다음에 할게요 뒤에는 다시 보지 않으며 지도·사진 위치도 열지 않고, 서버의 동의 필요 응답은 입력을 지킨 채 시트로 이어진다", async () => {
  assert.equal(locationPickStep(true, false), "ask");
  assert.equal(locationPickStep(true, true), "blocked", "같은 작성 화면에서 시트를 다시 띄우지 않고 동의 없이 지도를 열지 않음");
  assert.equal(locationPickStep(false, true), "open", "동의 회원");
  // 동의 전에 올린 사진은 위치가 지워져 있어 안내한다. 수정 화면의 기존 사진과 지운 사진은 세지 않는다
  assert.equal(hasPhotoWithoutLocation([{ type: "IMAGE", useLocation: false }]), true);
  assert.equal(hasPhotoWithoutLocation([{ type: "IMAGE", useLocation: true }, { type: "IMAGE", existing: {} }, { type: "IMAGE", removed: true }, { type: "AUDIO" }]), false);
  // 위치를 저장하거나 서버가 다시 계산하는 저장은 보내기 직전에 지금 동의 상태를 확인한다. 위치를 고른 뒤 철회했어도 막고, 위치를 빼면 그대로 저장한다(#716 리뷰)
  const keep = { sent: undefined, savedMode: undefined, attachmentsChanged: false };
  assert.equal(savesLocation({ ...keep, sent: { mode: "MANUAL", latitude: 37.5, longitude: 127 } }), true, "고른 위치");
  assert.equal(savesLocation({ ...keep, sent: { mode: "AUTO" } }), true, "사진 위치");
  assert.equal(savesLocation({ ...keep, sent: { mode: "NONE" } }), false, "위치를 빼면 동의 없이 저장");
  assert.equal(savesLocation({ ...keep, savedMode: "AUTO", attachmentsChanged: true }), true, "저장된 AUTO의 첨부 변경은 서버가 다시 계산");
  assert.equal(savesLocation({ ...keep, savedMode: "AUTO" }), false, "위치·첨부를 그대로 두면 저장된 위치 유지");
  assert.equal(savesLocation({ ...keep, savedMode: "MANUAL", attachmentsChanged: true }), false, "고른 위치는 다시 계산하지 않음");
  // 동의 확인 응답이 늦는 동안 작성 화면을 떠나거나, 나가기를 확정했거나, 위치·본문을 바꿨거나, 다른 회원으로 바뀌었으면
  // 처음 누른 값으로 저장 API를 부르지 않는다(#716 리뷰)
  const saves: string[] = [];
  const save = async () => { saves.push("save"); };
  const same = () => JSON.stringify({ content: "같은 본문" });
  let answer!: (check: "consented" | "required" | "other-member") => void;
  const slow = () => new Promise<"consented" | "required" | "other-member">(resolve => { answer = resolve; });
  let onScreen = true;
  const leaving = saveAfterLocationCheck({ withLocation: true, consentNow: slow, inputKey: same, active: () => onScreen, save });
  onScreen = false;
  answer("consented");
  assert.equal(await leaving, "cancelled", "동의 조회 중 화면이 닫힘");
  // "저장하지 않고 나가기"를 확정하면 화면 전환이 끝나기 전(아직 떠 있음)에 동의 응답이 와도 저장하지 않는다
  let leaveAnswer = false;
  const guard = createUnsavedChangesGuard(() => leaveAnswer);
  let abandoned = false;
  const unregister = guard.register(() => { abandoned = true; });
  const confirmedLeave = saveAfterLocationCheck({ withLocation: true, consentNow: slow, inputKey: same, active: () => !abandoned, save });
  assert.equal(guard.confirmNavigation(), false);
  assert.equal(abandoned, false, "나가기를 취소하면 제출을 버리지 않음");
  leaveAnswer = true;
  assert.equal(guard.confirmNavigation(), true);
  answer("consented");
  assert.equal(await confirmedLeave, "cancelled", "나가기 확정 뒤 먼저 온 동의 응답");
  unregister();
  let input = JSON.stringify({ content: "처음 본문", location: "MANUAL" });
  const changed = saveAfterLocationCheck({ withLocation: true, consentNow: slow, inputKey: () => input, active: () => true, save });
  input = JSON.stringify({ content: "처음 본문", location: "NONE" });
  answer("consented");
  assert.equal(await changed, "changed", "확인 중 위치를 빼면 이전 위치를 보내지 않음");
  assert.equal(await saveAfterLocationCheck({ withLocation: true, consentNow: async () => "other-member", inputKey: same, active: () => true, save }), "account", "다른 탭에서 계정을 바꿈");
  assert.equal(await saveAfterLocationCheck({ withLocation: true, consentNow: async () => "required", inputKey: same, active: () => true, save }), "consent", "미동의면 보내지 않고 동의를 받음");
  assert.deepEqual(saves, [], "위 다섯 경우 모두 저장 API 요청 없음");
  assert.equal(await saveAfterLocationCheck({ withLocation: true, consentNow: async () => "consented", inputKey: same, active: () => true, save }), "sent");
  assert.equal(await saveAfterLocationCheck({ withLocation: false, consentNow: async () => { throw new Error("묻지 않아야 함"); }, inputKey: same, active: () => true, save }), "sent", "위치 없는 저장은 동의를 묻지 않음");
  assert.deepEqual(saves, ["save", "save"]);
  // 첨부를 바꿔도 동의 전에는 사진 위치 후보를 묻지 않고, 동의하면 지금 첨부 조합으로 묻는다(#716 리뷰)
  assert.equal(photoCandidateLookup({ checkAuto: true, autoDefault: false, consentRequired: true }), false, "동의 전 후보 요청 없음");
  assert.equal(photoCandidateLookup({ checkAuto: true, autoDefault: false, consentRequired: false }), true, "동의 뒤 후보 요청");
  assert.equal(photoCandidateLookup({ checkAuto: false, autoDefault: false, consentRequired: false }), false, "위치를 빼면 묻지 않음");
  const required = new ApiError(403, "LOCATION_CONSENT_REQUIRED", "위치정보 동의가 필요해요.");
  assert.equal(diaryWriteFailure(required, "create"), "location-consent");
  assert.equal(diaryLocationFailure(required), "location-consent");
  assert.equal(diaryWriteFailure(new ApiError(403, "FORBIDDEN", "권한 없음"), "create"), "forbidden", "다른 403은 접근 확인");
});


test("#678-S4 새 일기의 장소 버튼은 확인된 위치와 후보 조회 상태를 구분하고 좌표가 있을 때만 ✕를 표시한다", () => {
  const draft = { creating: true, consented: true, hasLocationPhoto: true };
  function view(value: Parameters<typeof submittedLocation>[0], auto: Parameters<typeof compactDiaryLocationView>[0]["auto"]) {
    const autoDefault = photoAutoDefault({ ...draft, value });
    const shown = submittedLocation(value, autoDefault, auto.candidate);
    const point = diaryLocationPresentation(undefined, shown, auto.candidate, false);
    return compactDiaryLocationView({ point, mode: shown?.mode, showAuto: shown?.mode === "AUTO" || autoDefault, auto });
  }
  const ready = { candidate, loading: false };
  assert.deepEqual(view(undefined, ready), { label: candidate.placeName, canClear: true });
  assert.deepEqual(view(undefined, { ...ready, candidate: { ...candidate, placeName: null } }), {
    label: "사진의 촬영 위치", canClear: true,
  });
  assert.deepEqual(view(undefined, { loading: true }), { label: "사진 위치를 확인하고 있어요", canClear: false });
  assert.deepEqual(view(undefined, { candidate: null, loading: false }), { label: "사진에 촬영 위치가 없어요", canClear: false });
  assert.deepEqual(view(undefined, { loading: false, error: "failed" }), { label: "사진 위치를 확인하지 못했어요", canClear: false });
  assert.deepEqual(view({ mode: "NONE" }, ready), { label: "지도에서 위치 붙이기", canClear: false });
  assert.deepEqual(view({ mode: "MANUAL", latitude: 0, longitude: 0, placeName: "공원" }, ready), { label: "공원", canClear: true });
  assert.equal(photoCandidateLookup({
    checkAuto: false, autoDefault: photoAutoDefault({ ...draft, value: undefined }), consentRequired: false,
  }), true, "위치 변경 취소로 선택을 비우면 후보를 다시 조회");
  assert.deepEqual(view(undefined, ready), { label: candidate.placeName, canClear: true }, "재조회 뒤 사진 주소 복원");
});
