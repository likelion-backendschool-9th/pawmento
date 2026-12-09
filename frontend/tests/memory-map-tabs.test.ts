import test from "node:test";
import assert from "node:assert/strict";
import { memoryMapArchiveLink, memoryMapLabels, memoryMapTabs } from "../features/map/utils/memoryMapTabs.ts";
import { shellLayout } from "../features/shell/utils/navigation.ts";

test("#979-S3 (고침 #233) 일반 모드의 다이어리 지도는 기억핀 하나뿐이고 산책 기록 주소를 담지 않는다", () => {
  const tabs = memoryMapTabs("7", "ACTIVE");
  assert.deepEqual(tabs.map((tab) => tab.label), ["기억핀"]);
  assert.ok(tabs.every((tab) => !tab.href.endsWith("/walks")));
});

test("#979-S3 기억의 정원은 산책 기록이 왼쪽, 추억 핀이 오른쪽이다", () => {
  assert.deepEqual(memoryMapTabs("7", "GARDEN").map(({ label, href }) => [label, href]), [
    ["산책 기록", "/pets/7/map/walks"],
    ["추억 핀", "/pets/7/map"],
  ]);
});

test("#1007-S22 기억의 정원에서 다이어리 → 지도는 산책 기록을 먼저 열고, 일반 모드는 기억핀을 연다", () => {
  assert.deepEqual(memoryMapArchiveLink("7", "GARDEN"), { label: "지도", href: "/pets/7/map/walks" });
  assert.deepEqual(memoryMapArchiveLink("7", "ACTIVE"), { label: "기억핀", href: "/pets/7/map" });
});

test("#1007-S23 산책 기록은 본문 여백을 두고, 산책하기만 지도가 본문을 가득 채운다", () => {
  const gardenWalks = shellLayout("/pets/7/map/walks/2026-12-08", "7", "GARDEN");
  assert.equal(gardenWalks.fillMap, false);
  assert.equal(gardenWalks.active, "diary");
  assert.equal(shellLayout("/pets/7/map", "7", "GARDEN").fillMap, false);
  const dailyWalks = shellLayout("/pets/7/map/walks", "7", "ACTIVE");
  assert.equal(dailyWalks.fillMap, false);
  assert.equal(dailyWalks.fillMap, false);
  assert.equal(shellLayout("/pets/7/map/walk", "7", "ACTIVE").fillMap, true);
  assert.equal(shellLayout("/places", undefined).fillMap, true);
});

test("#1007-S24 두 칸이 같은 문구를 쓰고, 일반 모드는 걸은 길을 말하지 않는다", () => {
  assert.equal(memoryMapLabels("GARDEN").intro, "함께 걸은 길과 추억을 남긴 장소를 다시 만나요.");
  assert.ok(!memoryMapLabels("ACTIVE").intro.includes("걸은 길"));
});

test("#1007-S26 일반 모드의 산책하기·산책 기록은 하단 메뉴의 지도를 켜지 않는다", () => {
  assert.equal(shellLayout("/pets/7/map/walk", "7", "ACTIVE").active, null);
  assert.equal(shellLayout("/pets/7/map/walks", "7", "ACTIVE").active, null);
  assert.equal(shellLayout("/pets/7/map/walks/2026-12-08", "7", "ACTIVE").active, null);
  assert.equal(shellLayout("/places", undefined).active, "places");
  assert.equal(shellLayout("/pets/7/map/walks", "7", "GARDEN").active, "diary");
});
