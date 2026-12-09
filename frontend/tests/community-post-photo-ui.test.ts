import assert from "node:assert/strict";
import test from "node:test";
import {
  isPhotoBackdropClick,
  nearestPhotoIndex,
  nextPhotoDeletionSequence,
  photoDragStarted,
  photoFocusIndexAfterRemove,
  photoMovedText,
  photoPositionText,
  photoUploadAnnouncement,
  shouldShowFullPhotoUndoNotice,
} from "../lib/photoInteractions.ts";
import { clampSlide } from "../lib/mediaAttachments.ts";

test("#1091-S3 드래그 임계 거리와 이동·삭제 안내를 계산한다", () => {
  assert.equal(photoDragStarted(4, 5), false);
  assert.equal(photoDragStarted(6, -6), true);
  assert.equal(photoMovedText("p1", 2), "p1, 3번째로 이동했어요.");
  const firstDeletion = { sequence: 0, removedKey: "1", photoKeys: ["2", "3"], hasDeletedPhoto: true };
  assert.equal(nextPhotoDeletionSequence(firstDeletion), 1);
  const secondDeletion = { ...firstDeletion, sequence: 1, removedKey: "2" };
  assert.equal(nextPhotoDeletionSequence(secondDeletion), 1);
  assert.equal(nextPhotoDeletionSequence({ ...secondDeletion, photoKeys: ["3"] }), 2);
  assert.equal(nextPhotoDeletionSequence({ ...secondDeletion, photoKeys: [], hasDeletedPhoto: false }), 1);
});

test("#1091-S3 밀거나 끈 위치에서 가장 가까운 사진과 현재 위치 안내를 계산한다", () => {
  const slides = [0, 332];
  assert.equal(nearestPhotoIndex(slides, 110), 0);
  const second = nearestPhotoIndex(slides, 230);
  assert.equal(second, 1);
  assert.equal(photoPositionText(second, slides.length), "2장 중 2번째 사진");
  const previous = clampSlide(second - 1, slides.length);
  assert.equal(photoPositionText(previous, slides.length), "2장 중 1번째 사진");
  assert.equal(clampSlide(previous - 1, slides.length), previous);
});

test("#1091-S11 마우스가 조금 움직인 클릭과 사진을 넘기는 끌기를 구분한다", () => {
  assert.equal(photoDragStarted(0), false);
  assert.equal(photoDragStarted(-7), false);
  assert.equal(photoDragStarted(-8), true);
  assert.equal(photoDragStarted(8), true);
});

test("#1091-S11 배경에서 시작하고 배경에서 놓은 클릭만 크게 보기를 닫는다", () => {
  const backdropClick = { startedOnBackdrop: true, endedOnBackdrop: true, clickedDialog: true };
  assert.equal(isPhotoBackdropClick(backdropClick), true);
  assert.equal(isPhotoBackdropClick({ ...backdropClick, startedOnBackdrop: false }), false);
  assert.equal(isPhotoBackdropClick({ ...backdropClick, endedOnBackdrop: false }), false);
  assert.equal(isPhotoBackdropClick({ ...backdropClick, clickedDialog: false }), false);
});

test("#1091-S3 삭제 안내가 남은 채 사진이 가득 찬 경우에만 되돌리기 안내를 표시한다", () => {
  const fullWithDeletion = { showUndo: true, full: true, canUndoRemove: false };
  assert.equal(shouldShowFullPhotoUndoNotice(fullWithDeletion), true);
  assert.equal(shouldShowFullPhotoUndoNotice({ ...fullWithDeletion, showUndo: false }), false);
  assert.equal(shouldShowFullPhotoUndoNotice({ ...fullWithDeletion, full: false }), false);
  assert.equal(shouldShowFullPhotoUndoNotice({ ...fullWithDeletion, full: false, canUndoRemove: true }), false);
});

test("#1091-S12 삭제 뒤 같은 자리의 사진, 마지막 사진 또는 사진 추가에 초점을 옮긴다", () => {
  assert.equal(photoFocusIndexAfterRemove(0, 3), 0);
  assert.equal(photoFocusIndexAfterRemove(1, 3), 1);
  assert.equal(photoFocusIndexAfterRemove(3, 3), 2);
  assert.equal(photoFocusIndexAfterRemove(0, 0), null);
});

test("#1091-S12 새 사진 여러 장의 업로드 안내를 한 문구로 합친다", () => {
  assert.equal(photoUploadAnnouncement([]), "");
  assert.equal(photoUploadAnnouncement(["prepared", "ready"]), "사진을 올리는 중이에요");
  assert.equal(photoUploadAnnouncement(["uploading", "uploading", "ready"]), "사진을 올리는 중이에요");
  assert.equal(photoUploadAnnouncement(["ready", "ready"]), "첨부 준비 완료");
  assert.equal(photoUploadAnnouncement(["ready", "uploading", "failed"]), "");
});
