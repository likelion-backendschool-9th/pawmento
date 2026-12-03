import test from "node:test";
import assert from "node:assert/strict";
import { clusterPins, visiblePinGroups } from "../features/map/utils/placeCluster.ts";

const pin = (id: string, x: number, y = 30) => ({ id, x, y, size: 34 });

test("#368-S1 칸 경계와 대각선에서 겹치는 핀을 한 묶음으로 표시한다", () => {
  assert.deepEqual(clusterPins([pin("a", 55, 55), pin("b", 56, 56), pin("c", 150)]).map(g => g.ids), [
    ["a", "b"], ["c"],
  ]);
});

test("#368-S1 숫자 버튼과 핀 또는 다른 숫자 버튼이 겹치면 다시 묶는다", () => {
  assert.deepEqual(clusterPins([pin("a", 0), pin("b", 0), pin("c", 36)]).map(g => g.ids), [["a", "b", "c"]]);
  const edge = { width: 390, height: 300 };
  assert.deepEqual(visiblePinGroups([pin("a", 6, 6), pin("b", 6, 6), pin("c", 55, 22)], null, edge), [
    { ids: ["a", "b"], x: 22, y: 22, size: 44 },
    { ids: ["c"], x: 55, y: 22, size: 34 },
  ]);
  assert.deepEqual(visiblePinGroups([pin("a", 386, 294), pin("b", 386, 294)], null, edge), [
    { ids: ["a", "b"], x: 368, y: 278, size: 44 },
  ]);
  assert.deepEqual(clusterPins([pin("a", 0), pin("b", 0), pin("c", 40), pin("d", 40)]).map(g => g.ids), [
    ["a", "b", "c", "d"],
  ]);

  const pins = Array.from({ length: 8 }, (_, index) => pin(String(index), 30 + index * 30));
  const groups = clusterPins(pins);
  assert.ok(groups.length > 1);
  assert.deepEqual(groups.flatMap(group => group.ids).sort(), pins.map(({ id }) => id));
  assert.deepEqual(clusterPins([...pins].reverse()), groups);
});

test("#368-S3 같은 배율에서 화면을 옮겨도 고정 묶음의 구성과 지도 좌표가 같다", () => {
  const viewport = { width: 390, height: 720 };
  const pins = [pin("a", 316, 64), pin("b", 333, 80), pin("c", 351, 75)];
  const placements = (shift: number) => visiblePinGroups(
    pins.map((item) => ({ ...item, x: item.x + shift })),
    null, viewport, { x: shift, y: 0 },
  ).map(({ ids, x, y }) => ({ ids, x: x - shift, y }));
  assert.deepEqual(placements(0).map(({ ids }) => ids), [["a", "b", "c"]]);
  assert.deepEqual(placements(-17), placements(0));
  assert.deepEqual(placements(18), placements(0));
});

test("#368-S1 지도 격자 경계와 화면 끝에서도 장소 묶음이 남는다", () => {
  const viewport = { width: 390, height: 300 };
  const origin = { x: 12, y: 7 };
  const adjacent = visiblePinGroups([pin("a", 67), pin("b", 68)], null, viewport, origin);
  assert.deepEqual(adjacent.map(({ ids }) => ids), [["a", "b"]]);
  const edge = visiblePinGroups([pin("a", 380), pin("b", 397)], null, viewport, origin);
  assert.deepEqual(edge, [{ ids: ["a", "b"], x: 368, y: 30, size: 44 }]);
});
