import test from "node:test";
import assert from "node:assert/strict";
import { sheetDragHeights, snapSheetSize } from "../features/map/utils/sheetDrag.ts";

test("#317-S5 손을 뗀 위치와 속도로 크기를 정하고 작은 시트는 아래로 끌어 숨긴다", () => {
  const heights = sheetDragHeights(680, 165);
  assert.equal(heights.small, 165);
  const middle = (heights.small + heights.half) / 2;
  assert.equal(snapSheetSize(heights, middle, 0, "small", 1), "half");
  assert.equal(snapSheetSize(heights, middle, 0, "half", -1), "small");
  const short = sheetDragHeights(220, 165);
  assert.equal(short.half, short.full);
  assert.equal(snapSheetSize(short, short.full, 0, "full", -1), "full");

  assert.equal(snapSheetSize(heights, 210, 0, "small", 1), "small");
  assert.equal(snapSheetSize(heights, 210, 0.6, "small", 1), "half");
  assert.equal(snapSheetSize(heights, 60, 0, "small", -1), "hidden");
});
