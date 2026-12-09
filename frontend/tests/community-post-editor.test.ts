import assert from "node:assert/strict";
import test from "node:test";
import { canSubmitPost } from "../features/community/utils/postEditorState.ts";
import { getPostPhotoSaveState, type NewPostPhoto } from "../features/community/utils/postPhotos.ts";

const writing = { category: "LIFE", title: "산책", body: "오늘", attachmentIds: [] };
const editing = { ...writing, attachmentIds: ["p1", "p2"] };
const photoUpload = {
  kind: "new",
  localId: "new",
  file: { name: "산책.jpg", type: "image/jpeg", size: 1 },
  assetId: "p3",
  status: "uploading",
  submitted: false,
} satisfies NewPostPhoto;
const waitingPhotos = [
  photoUpload,
  { ...photoUpload, status: "failed", message: "업로드 실패" },
] satisfies NewPostPhoto[];

const blockedPhotoStates = [
  { name: "사진 준비 중", canSave: false },
  ...waitingPhotos.map((photo) => ({ name: photo.status, canSave: getPostPhotoSaveState([photo]).canSave })),
];

test("#1091-S7 작성은 제목과 본문이 모두 있고 사진과 요청을 기다리지 않을 때 등록된다", () => {
  const canRegister = (current = writing, photosReady = true, busy = false) =>
    canSubmitPost({ current, photosReady, busy });

  assert.equal(canRegister(), true);
  for (const [title, body] of [["", ""], ["산책", ""], ["", "오늘"], [" \t", "오늘"], ["산책", " \n"]]) {
    assert.equal(canRegister({ ...writing, title, body }), false, JSON.stringify({ title, body }));
  }
  assert.equal(canRegister({ ...writing, category: "" }), false, "카테고리 없음");
  for (const { name, canSave } of blockedPhotoStates) {
    assert.equal(canRegister(writing, canSave), false, name);
  }
  assert.equal(canRegister(writing, true, true), false, "등록 응답 대기 중");
});

test("#1091-S7 수정은 유효한 입력이나 사진 순서가 달라졌을 때만 저장된다", () => {
  const canSave = (changes: Partial<typeof editing> = {}, photosReady = true, busy = false) =>
    canSubmitPost({ current: { ...editing, ...changes }, original: editing, photosReady, busy });

  assert.equal(canSave(), false);
  assert.equal(canSave({ title: " 산책\t", body: "오늘 " }), false);
  assert.equal(canSave({ body: "\n오늘\t" }), false);
  for (const changes of [
    { category: "CARE" },
    { title: "저녁 산책" },
    { body: "오늘은" },
    { attachmentIds: ["p2", "p1"] },
    { attachmentIds: ["p1"] },
    { attachmentIds: ["p1", "p3"] },
    { attachmentIds: ["p1", "p2", "p3"] },
  ]) {
    assert.equal(canSave(changes), true, JSON.stringify(changes));
  }
  assert.equal(canSave({ body: "오늘" }), false, "본문을 고쳤다가 원래 값으로 되돌림");
  const multiline = { ...editing, title: "첫 줄\n둘째 줄" };
  assert.equal(
    canSubmitPost({ current: multiline, original: multiline, photosReady: true, busy: false }),
    false,
    "줄바꿈이 든 제목을 고치지 않으면 변경으로 보지 않음",
  );
  assert.equal(
    canSubmitPost({ current: { ...multiline, body: "오늘은" }, original: multiline, photosReady: true, busy: false }),
    true,
    "줄바꿈이 든 제목의 글도 본문만 고쳐 저장할 수 있음",
  );
  assert.equal(canSave({ category: "CARE", title: "" }), false);
  assert.equal(canSave({ category: "CARE", body: " \t" }), false);
  for (const photoState of blockedPhotoStates) {
    assert.equal(canSave({ body: "오늘은" }, photoState.canSave), false, photoState.name);
  }
  assert.equal(canSave({ body: "오늘은" }, true, true), false, "저장 응답 대기 중");
});
