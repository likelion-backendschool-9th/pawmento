import { profileOrbit } from "../features/shell/utils/profileOrbit.ts";
import test from "node:test";
import assert from "node:assert/strict";
import {
  activeNavigation,
  appNavigation,
} from "../features/shell/utils/navigation.ts";
import { moreMenus } from "../features/mypage/utils/moreMenus.ts";
import {
  anotherMemory,
  gardenMemories,
} from "../features/garden/utils/gardenMemories.ts";
import { journalItems } from "../features/diary/utils/journalItems.ts";

const items = journalItems({
  diaries: [
    {
      id: "same-id",
      petId: "bori",
      type: "TEXT",
      recordedDate: "2026-11-24",
      createdAt: "2026-11-24T00:00:00Z",
      updatedAt: "2026-11-24T00:00:00Z",
      body: "일기",
      photoUrl: "",
    },
    {
      id: "other",
      petId: "coco",
      type: "TEXT",
      recordedDate: "2026-11-24",
      createdAt: "2026-11-24T00:00:00Z",
      updatedAt: "2026-11-24T00:00:00Z",
      body: "다른 아이의 일기",
      photoUrl: "",
    },
  ],
  questionAnswers: [
    {
      id: "same-id",
      petId: "bori",
      promptId: "p1",
      questionId: "q1",
      questionSnapshot: "어떤 하루였나요?",
      registeredAt: "2026-11-24T00:00:00Z",
      updatedAt: "2026-11-24T00:00:00Z",
      body: "답변",
      photoUrl: "",
    },
  ],
});

test("#233-S2 (고침 #233: 오늘의 질문을 다이어리 탭으로) 일기·달력·지도·오늘의 질문·미디어는 다이어리 하단 항목을 활성화한다", () => {
  for (const suffix of [
    "diary",
    "diary/new",
    "diary/a/edit",
    "calendar",
    "map",
    "questions",
    "questions/prompts/p1",
    "questions/answers/a",
    "questions/answers/new",
    "questions/history",
    "media",
    "records/old",
    "timeline",
  ])
    assert.equal(activeNavigation(`/pets/bori/${suffix}`, "bori"), "diary");
  assert.equal(activeNavigation("/pets/bori/diary-other", "bori"), null);
  assert.equal(activeNavigation("/pets/coco/diary", "bori"), null);
});
test("#233-S2 (고침 #633: 중앙 프로필 홈, 고침 #819: 더보기 메뉴 정리) 다이어리·지도/우체통·홈·커뮤니티·피드 순서를 유지하고 정원 모드는 더보기에서 정보 지도로 들어간다", () => {
  assert.deepEqual(
    appNavigation("bori").map((x) => x.label),
    ["다이어리", "지도", "홈", "커뮤니티", "피드"],
  );
  const garden = appNavigation("bori", "GARDEN");
  assert.equal(garden.length, 5);
  assert.equal(garden[2].key, "home");
  assert.equal(garden[2].href, "/home");
  assert.deepEqual(garden.map((x) => x.label), ["다이어리", "우체통", "홈", "커뮤니티", "피드"]);
  assert.equal(garden.at(-1)?.key, "mypage");
  assert.equal(garden[1].key, "mailbox");
  assert.equal(garden[1].href, "/pets/bori/garden/mailbox/new");
  assert.equal(
    activeNavigation("/pets/bori/garden/mailbox/new", "bori"),
    "mailbox",
  );
  assert.equal(
    activeNavigation("/pets/bori/garden/postcards/new", "bori"),
    "mailbox",
  );
  assert.equal(appNavigation("bori")[1].href, "/places");
  assert.equal(appNavigation("bori")[3].icon, "comment");
  assert.equal(appNavigation("bori")[4].href, "/me");
  assert.equal(activeNavigation("/me/activity"), "mypage");
  assert.equal(activeNavigation("/more"), null);
  assert.equal(activeNavigation("/account"), null);
  assert.equal(appNavigation()[0].href, "/pets");
  assert.equal(activeNavigation("/places"), "places");
  assert.equal(activeNavigation("/me"), "mypage");
  assert.equal(activeNavigation("/pets/bori/garden", "bori"), "home");
  assert.deepEqual(
    moreMenus({ admin: false, mode: "ACTIVE" }).map((x) => x.href),
    ["/account", "/policies", "/notices", "/inquiry", "/settings"],
  );
  assert.deepEqual(
    moreMenus({ admin: true, mode: "GARDEN" }).map((x) => x.href),
    ["/account", "/policies", "/notices", "/inquiry", "/places", "/settings", "/admin/reports"],
    "정원 모드는 하단에 지도가 없어 더보기가 정보 지도의 유일한 입구다",
  );
});
test("#233-S6 나비는 선택한 아이의 데모 일기/답변을 모으되 종류별 동일 ID를 구분한다", () => {
  const candidates = gardenMemories("demo", "bori", items);
  assert.equal(candidates.length, 2);
  assert.equal(new Set(candidates.map((x) => x.key)).size, 2);
  assert.deepEqual(
    candidates.map((x) => x.href),
    ["/pets/bori/diary/same-id", "/pets/bori/questions/answers/same-id"],
  );
  assert.deepEqual(gardenMemories("http", "bori", items), []);
  assert.deepEqual(gardenMemories(null, "bori", items), []);
  assert.deepEqual(gardenMemories("demo", "missing", items), []);
});
test("#233-S6 다른 기억은 직전 항목을 반복하지 않고 단일·빈 후보를 처리한다", () => {
  const candidates = gardenMemories("demo", "bori", items);
  assert.equal(
    anotherMemory(candidates, candidates[0].key, () => 0)?.key,
    candidates[1].key,
  );
  assert.equal(
    anotherMemory([candidates[0]], candidates[0].key)?.key,
    candidates[0].key,
  );
  assert.equal(anotherMemory([], candidates[0].key), null);
  assert.equal(
    anotherMemory(candidates, null, () => 0.999)?.key,
    candidates[1].key,
  );
});


test("#633-S1 프로필은 홈 축의 위쪽 반원에만 배치하고 많은 아이는 원호를 따라 처음부터 끝까지만 이동한다", () => {
  assert.deepEqual(profileOrbit(0), []);
  assert.deepEqual(profileOrbit(1).map(x => x.angle), [0]);
  assert.deepEqual(profileOrbit(5).map(x => x.angle), [-56, -28, 0, 28, 56]);
  const visible = (rotation: number) => profileOrbit(8, rotation).filter(x => x.visible).map(x => x.index);
  assert.deepEqual(visible(0), [0, 1, 2, 3, 4]);
  assert.deepEqual(visible(1), [1, 2, 3, 4, 5]);
  assert.deepEqual(profileOrbit(8, 8), profileOrbit(8, 3));
  assert.deepEqual(profileOrbit(8, -8), profileOrbit(8, 0));
  assert.deepEqual(visible(3), [3, 4, 5, 6, 7]);
  assert.equal(profileOrbit(8, 0).filter(x => x.peek).length, 1);
  assert.equal(profileOrbit(8, 1).filter(x => x.peek).length, 2);
  for (const rotation of [0, .25, 2, 7.5, -3]) {
    const items = profileOrbit(8, rotation).filter(x => x.visible);
    assert.ok(items.length > 0 && items.length <= 5);
    assert.ok(items.every(x => x.angle >= -56 && x.angle <= 56));
    assert.equal(new Set(items.map(x => x.index)).size, items.length);
  }
});
