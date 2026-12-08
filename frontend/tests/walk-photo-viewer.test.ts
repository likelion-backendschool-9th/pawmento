import test from "node:test";
import assert from "node:assert/strict";
import { canStepPhoto, stepPhoto, swipeDelta, SWIPE_MIN_PX } from "../features/map/utils/photoViewer.ts";

test("#967-S7 사진 3장에서 첫 사진의 이전, 마지막 사진의 다음은 범위를 벗어나지 않고 버튼이 꺼진다", () => {
  assert.equal(canStepPhoto(0, -1, 3), false);
  assert.equal(stepPhoto(0, -1, 3), 0);
  assert.equal(canStepPhoto(2, 1, 3), false);
  assert.equal(stepPhoto(2, 1, 3), 2);
  assert.equal(stepPhoto(0, 1, 3), 1);
  assert.equal(stepPhoto(2, -1, 3), 1);
  // 사진이 1장이면 어느 쪽으로도 넘기지 않는다
  assert.equal(canStepPhoto(0, 1, 1), false);
  assert.equal(canStepPhoto(0, -1, 1), false);
});

test("#967-S7 왼쪽으로 넘기면 다음, 오른쪽으로 넘기면 이전이고, 짧게 움직이면 넘기지 않는다", () => {
  assert.equal(swipeDelta(200, 200 - SWIPE_MIN_PX), 1);
  assert.equal(swipeDelta(200, 200 + SWIPE_MIN_PX), -1);
  assert.equal(swipeDelta(200, 200 - SWIPE_MIN_PX + 1), 0);
});
