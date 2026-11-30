import test from "node:test";
import assert from "node:assert/strict";
import { clusterPins } from "../features/map/utils/placeCluster.ts";

const pin = (id: string, x: number, y = 30) => ({ id, x, y, size: 34 });

test("#368-S1 칸 경계와 대각선에서 겹치는 핀을 한 묶음으로 표시한다", () => {
  assert.deepEqual(clusterPins([pin("a", 55, 55), pin("b", 56, 56), pin("c", 150)]).map(g => g.ids), [
    ["a", "b"], ["c"],
  ]);
});

test("#368-S1 숫자 버튼과 핀 또는 다른 숫자 버튼이 겹치면 다시 묶는다", () => {
  assert.deepEqual(clusterPins([pin("a", 0), pin("b", 0), pin("c", 36)]).map(g => g.ids), [["a", "b", "c"]]);
  assert.deepEqual(clusterPins([pin("a", 0), pin("b", 0), pin("c", 40), pin("d", 40)]).map(g => g.ids), [
    ["a", "b", "c", "d"],
  ]);
});
