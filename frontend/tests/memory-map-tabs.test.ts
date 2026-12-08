import test from "node:test";
import assert from "node:assert/strict";
import { memoryMapTabs } from "../features/map/utils/memoryMapTabs.ts";

test("#979-S3 일반 모드의 다이어리 지도는 기억 핀 하나뿐이고 산책 기록 주소를 담지 않는다", () => {
  const tabs = memoryMapTabs("7", "ACTIVE");
  assert.deepEqual(tabs.map((tab) => tab.label), ["기억 핀"]);
  assert.ok(tabs.every((tab) => !tab.href.endsWith("/walks")));
});

test("#979-S3 기억의 정원은 산책 기록이 왼쪽, 추억 핀이 오른쪽이다", () => {
  assert.deepEqual(memoryMapTabs("7", "GARDEN").map(({ label, href }) => [label, href]), [
    ["산책 기록", "/pets/7/map/walks"],
    ["추억 핀", "/pets/7/map"],
  ]);
});
