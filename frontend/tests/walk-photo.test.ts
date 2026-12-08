import assert from "node:assert/strict";
import test from "node:test";
import { WALK_PHOTO_ACCEPT, WALK_PHOTO_HEIC_UNSUPPORTED, WALK_PHOTO_UNREADABLE, walkPhotoDecodeProblem, walkPhotoProblem, walkPhotoSize } from "../features/map/utils/walkPhoto.ts";

test("#1007-S13 큰 사진은 비율을 지키며 긴 변 1280px로 줄이고, 작은 사진은 크기를 그대로 둔다", () => {
  assert.deepEqual(walkPhotoSize(4032, 3024), { width: 1280, height: 960 });
  assert.deepEqual(walkPhotoSize(3024, 4032), { width: 960, height: 1280 });
  assert.deepEqual(walkPhotoSize(800, 600), { width: 800, height: 600 });
});

test("#1007-S12 카메라·사진첩 사진은 15MB까지 받고, 넘거나 사진이 아니면 이유를 알린다", () => {
  assert.equal(walkPhotoProblem({ type: "image/jpeg", size: 5 * 1024 * 1024 }), null);
  assert.equal(walkPhotoProblem({ type: "image/heic", size: 3 * 1024 * 1024 }), null);
  assert.equal(walkPhotoProblem({ type: "image/jpeg", size: 16 * 1024 * 1024 }), "15MB 이하의 사진을 선택해 주세요.");
  assert.equal(walkPhotoProblem({ type: "application/pdf", size: 1024 }), "사진을 읽지 못했어요. 다른 사진을 선택해 주세요.");
});

test("#1007-S12 파일 선택은 HEIC를 요청하지 않아 iPhone이 JPEG로 바꿔 넘긴다", () => {
  assert.equal(WALK_PHOTO_ACCEPT, "image/jpeg,image/png");
});

test("#1007-S12 브라우저가 HEIC 원본을 그리지 못하면 JPG로 바꾸는 방법을 알린다", () => {
  assert.equal(walkPhotoDecodeProblem({ type: "image/heic", name: "IMG_0001.HEIC" }), WALK_PHOTO_HEIC_UNSUPPORTED);
  assert.equal(walkPhotoDecodeProblem({ type: "", name: "IMG_0002.heif" }), WALK_PHOTO_HEIC_UNSUPPORTED);
  assert.equal(walkPhotoDecodeProblem({ type: "image/jpeg", name: "broken.jpg" }), WALK_PHOTO_UNREADABLE);
});
