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
  const edge = { width: 390, height: 300 };
  assert.deepEqual(clusterPins([pin("a", 6, 6), pin("b", 6, 6), pin("c", 55, 22)], null, edge), [
    { ids: ["a", "b", "c"], x: 33, y: 22, size: 44 },
  ]);
  assert.deepEqual(clusterPins([pin("a", 386, 294), pin("b", 386, 294)], null, edge), [
    { ids: ["a", "b"], x: 368, y: 278, size: 44 },
  ]);
  assert.deepEqual(clusterPins([pin("a", 0), pin("b", 0), pin("c", 40), pin("d", 40)]).map(g => g.ids), [
    ["a", "b", "c", "d"],
  ]);
});

test("limits chains of overlapping pins without losing places", () => {
  const pins = Array.from({ length: 8 }, (_, index) => pin(String(index), 30 + index * 30));
  const groups = clusterPins(pins);
  assert.ok(groups.length > 1);
  assert.deepEqual(groups.flatMap(group => group.ids).sort(), pins.map(({ id }) => id));
  assert.deepEqual(clusterPins([...pins].reverse()), groups);
});
