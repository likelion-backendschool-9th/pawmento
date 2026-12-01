import test from "node:test";
import assert from "node:assert/strict";
import { diaryCard, appendDiaryPage, diaryReadRoute } from "../features/diary/utils/diaryReadView.ts";
import { connectDiaryReadAccess } from "../features/diary/utils/connectDiaryReadAccess.ts";
import { createDiaryReadScope } from "../features/diary/hooks/diaryReadScope.ts";
import { createServerPetSelection } from "../features/pet/utils/serverPetSelection.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import type { DiaryReadEntry } from "../features/diary/types/DiaryRead.ts";

function record(id = "1"): DiaryReadEntry {
  return { diaryId: id, petId: "7", createdBy: "2", author: { memberId: "2", displayName: "작성 당시 이름" }, title: null, content: "전체 본문", recordedDate: "2026-12-01", createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", version: 3, location: null,
    attachments: [{ assetId: "10", type: "IMAGE", available: false, contentUrl: null, thumbnailUrl: null, mimeType: "image/jpeg", sizeBytes: 1, durationMs: null, width: 10, height: 10 },
      { assetId: "11", type: "AUDIO", available: true, contentUrl: "/api/v1/diaries/1/attachments/11?petId=7", thumbnailUrl: null, mimeType: "audio/mp4", sizeBytes: 2, durationMs: 2000, width: null, height: null }] };
}

test("#407-S1 표시 모델은 서버 스냅샷·무제목·첨부 상태를 보존하고 전체 응답을 바꾸지 않는다", () => {
  const entry = record(); const before = structuredClone(entry);
  assert.deepEqual(diaryCard(entry), { id: "1", petId: "7", title: "제목 없는 일기", date: "2026-12-01", author: "작성 당시 이름", photoUrl: undefined, voice: true });
  entry.attachments[0] = { ...entry.attachments[0], available: true, contentUrl: "/api/v1/diaries/1/attachments/10?petId=7", thumbnailUrl: "/api/v1/diaries/1/attachments/10/thumbnail?petId=7" };
  assert.equal(diaryCard(entry).photoUrl, entry.attachments[0].thumbnailUrl);
  assert.equal(diaryCard(entry).voice, false);
  assert.equal(entry.content, before.content); assert.equal(entry.version, before.version); assert.equal(entry.location, null);
  assert.deepEqual(entry.author, before.author);
  entry.author.displayName = ""; assert.equal(diaryCard(entry).author, "작성자 미상");
});

test("#407-S2 성공 페이지만 서버 순서로 이어 붙이고 읽기 경로만 허용한다", () => {
  const page = { items: [record("2"), record("3"), record("3")], page: 1, size: 9, totalElements: 3, totalPages: 2 };
  const previous = [record("1"), record("2")];
  assert.deepEqual(appendDiaryPage(previous, page).map((item) => item.diaryId), ["1", "2", "3"]);
  assert.deepEqual(previous.map((item) => item.diaryId), ["1", "2"]);
  assert.equal(diaryReadRoute("/pets/7/diary", "7")?.kind, "list");
  assert.equal(diaryReadRoute("/pets/7/calendar", "7")?.kind, "calendar");
  assert.deepEqual(diaryReadRoute("/pets/7/diary/13", "7"), { kind: "detail", diaryId: "13" });
  for (const path of ["/pets/7/diary/new", "/pets/7/diary/1/edit", "/pets/8/diary", "/pets/7/questions", "/pets/7/records/new"]) assert.equal(diaryReadRoute(path, "7"), null, path);
});

test("#407-S3 일기 목록·달력 403은 공통 아이를 차단하고 재확인 뒤에도 이전 요청은 폐기한다", async () => {
  const hint = createPetSelectionHint(() => { throw Error("blocked"); });
  let lost = 0;
  const pet = createServerPetSelection("1", async (id) => ({ id, name: "친구", tag: "tag", species: "CAT", mode: "GARDEN", accessRole: "FAMILY", birthday: null, birthYear: null, ageByYear: null, profilePhoto: null }), hint, () => { lost++; });
  await pet.confirm("7");
  const context = () => ({ source: "http" as const, sessionReady: true, accountId: "1", petId: pet.getSnapshot().requestedId, petReady: pet.getSnapshot().status === "ready" });
  const scope = createDiaryReadScope(context());
  let currentSession = true;
  const disconnect = connectDiaryReadAccess(scope, pet, context, () => currentSession);
  const list = scope.begin("list")!, calendar = scope.begin("calendar")!;
  scope.reject(calendar, "pet-access-lost");
  assert.equal(pet.getSnapshot().status, "forbidden"); assert.equal(scope.isCurrent(list), false);
  await pet.confirm("7");
  assert.equal(pet.getSnapshot().status, "ready"); assert.equal(scope.isCurrent(list), false);
  const next = scope.begin("detail")!; assert(next);
  scope.reject(next, "request-failed"); assert.equal(pet.getSnapshot().status, "ready", "일기 하나 실패는 아이 차단이 아님");
  scope.reject(next, "session-lost"); assert.equal(pet.getSnapshot().status, "session-lost"); assert.equal(lost, 1);
  currentSession = false; disconnect();
});


test("#407-S4 A의 지연 403이 B 선택 확인과 겹쳐도 B는 차단되지 않는다", async () => {
  const hint = createPetSelectionHint(() => { throw Error("blocked"); });
  const animal = (id: string) => ({ id, name: "친구", tag: "tag", species: "CAT" as const, mode: "GARDEN" as const, accessRole: "FAMILY" as const, birthday: null, birthYear: null, ageByYear: null, profilePhoto: null });
  let finishB!: (value: ReturnType<typeof animal>) => void;
  const pet = createServerPetSelection("1", (id) => id === "8" ? new Promise(resolve => { finishB = resolve; }) : Promise.resolve(animal(id)), hint, () => {});
  await pet.confirm("7");
  const context = () => ({ source: "http" as const, sessionReady: true, accountId: "1", petId: pet.getSnapshot().requestedId, petReady: pet.getSnapshot().status === "ready" });
  const scope = createDiaryReadScope(context());
  const disconnect = connectDiaryReadAccess(scope, pet, context, () => true);
  const oldList = scope.begin("list")!;
  const selectingB = pet.confirm("8");
  assert.equal(pet.getSnapshot().status, "loading");
  // React의 다음 context 동기화 전에 A의 목록이 403을 반환한다.
  scope.reject(oldList, "pet-access-lost");
  assert.equal(pet.getSnapshot().status, "loading");
  assert.equal(pet.getSnapshot().requestedId, "8");
  finishB(animal("8"));
  assert.equal(await selectingB, true);
  assert.equal(pet.getSnapshot().status, "ready");
  assert.equal(pet.getSnapshot().pet?.id, "8");
  assert.equal(scope.isCurrent(oldList), false);
  const nextList = scope.begin("list")!;
  assert(nextList);
  assert.equal(scope.isCurrent(nextList), true);
  disconnect();
});
