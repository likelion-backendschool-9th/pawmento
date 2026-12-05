import test from "node:test";
import assert from "node:assert/strict";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import { createServerPetSelection, type AccountSelectionSource } from "../features/pet/utils/serverPetSelection.ts";
import { emptyPetEntry, hidesAppMenu } from "../features/pet/utils/emptyPetEntry.ts";
import type { ServerPet, ServerPetState } from "../features/pet/types/ServerPet.ts";

// 시나리오는 docs/pet/home-entry.md(#626)의 0마리 최초 설정 경계에 있다. 이슈 #691

const pet = (id: string): ServerPet => ({ id, name: "친구", tag: "tag", species: "CAT", mode: "ACTIVE", accessRole: "FAMILY", birthday: null, birthYear: null, ageByYear: null, profilePhoto: null });
const error = (code: string) => new ApplicationError(code, code);
function hint() {
  const values = new Map<string, string>();
  return createPetSelectionHint(() => ({ getItem: (key) => values.get(key) ?? null, setItem: (key, value) => { values.set(key, value); }, removeItem: (key) => { values.delete(key); } }));
}
function selectionWith(list: () => Promise<ServerPet[]>, get: (id: string) => Promise<ServerPet> = async (id) => pet(id), save: () => Promise<void> = async () => undefined) {
  const puts: string[] = [];
  const account: AccountSelectionSource = { get: async () => ({ petId: null, version: 0 }), put: async (petId, version) => { puts.push(petId); await save(); return { petId, version: version + 1 }; }, list };
  return { selection: createServerPetSelection("a", get, hint(), () => undefined, () => true, Date.now, account), puts };
}
const idle = { status: "idle" } as const;
const settle = () => new Promise((done) => setImmediate(done));

test("#626-S2 소유·가족을 합친 목록이 0마리일 때만 첫 선택이고, 가족 아이 1마리는 홈으로 연결한다", async () => {
  const empty = selectionWith(async () => []).selection;
  // 새 세션의 첫 렌더링은 목록을 확인하기 전이라 일반 화면의 내용·요청을 열지 않는다
  for (const path of ["/home", "/community"]) assert.equal(emptyPetEntry(path, undefined, empty.getSnapshot(), idle), "checking", `확인 전 ${path}`);
  await empty.resolve(undefined, true);
  assert.equal(empty.getSnapshot().status, "empty");
  assert.equal(emptyPetEntry("/home", undefined, empty.getSnapshot(), idle), "welcome");

  const family = selectionWith(async () => [pet("4")]).selection;
  await family.resolve(undefined, true);
  assert.equal(family.getSnapshot().pet?.accessRole, "FAMILY", "소유 0·가족 1은 그 아이로 연결");
  assert.equal(emptyPetEntry("/home", undefined, family.getSnapshot(), idle), "open");
});

test("#626-S2 [외부] 목록 조회 실패·응답 유실은 0마리로 보지 않고 일반 화면을 연 채 두지 않는다", async () => {
  let fail = true;
  const { selection } = selectionWith(async () => { if (fail) throw error("REQUEST_FAILED"); return []; });
  await selection.resolve();
  assert.deepEqual(selection.getSnapshot(), { status: "error", pet: null, requestedId: null });
  for (const path of ["/home", "/community", "/me"]) assert.equal(emptyPetEntry(path, undefined, selection.getSnapshot(), idle), "failed", path);
  const loading: ServerPetState = { status: "loading", pet: null, requestedId: null };
  assert.equal(emptyPetEntry("/community", undefined, loading, idle), "checking", "확인 전에는 내용을 열지 않음");
  fail = false; await selection.resolve();
  assert.equal(selection.getSnapshot().status, "empty", "다시 시도해 목록을 확인한 뒤에만 첫 선택");
});

test("#626-S3 0마리면 일반 화면·내 정보 직접 주소는 첫 선택으로 보내고, 등록·초대 참여·관리자 화면은 연다", async () => {
  const empty: ServerPetState = { status: "empty", pet: null, requestedId: null };
  for (const path of ["/home", "/community", "/community/new", "/places", "/more", "/me", "/me/activity", "/settings", "/account", "/pets", "/pets/manage/1", "/family/invite/1"]) {
    assert.equal(emptyPetEntry(path, undefined, empty, idle), "welcome", path);
  }
  for (const path of ["/pets/new", "/family/join", "/admin/reports"]) assert.equal(emptyPetEntry(path, undefined, empty, idle), "open", path);
  // 최초 설정 단계와 확인 중인 화면에는 일반 메뉴가 없다. 함께하는 아이가 있는 회원의 등록 화면에는 있다
  assert.equal(hidesAppMenu("/pets/new", "open", empty, idle), true);
  assert.equal(hidesAppMenu("/family/join", "open", { status: "loading", pet: null, requestedId: null }, idle), true);
  assert.equal(hidesAppMenu("/community", "checking", { status: "loading", pet: null, requestedId: "1" }, idle), true);
  assert.equal(hidesAppMenu("/pets/new", "open", { status: "ready", pet: pet("1"), requestedId: "1" }, idle), false);
  assert.equal(hidesAppMenu("/community", "open", { status: "ready", pet: pet("1"), requestedId: "1" }, idle), false);

  // 이번 세션에 확인한 아이의 가족 관계가 다른 기기에서 해제된 뒤 다른 일반 화면으로 이동하면, 확인이 끝날 때까지 열지 않는다
  let family = [pet("3")];
  let lost = false;
  let release = () => {};
  const moved = selectionWith(async () => family, (id) => new Promise((done, fail) => { release = () => lost ? fail(error("FORBIDDEN")) : done(pet(id)); })).selection;
  const entering = moved.enter("/home|", undefined, true);
  await settle(); release(); await entering;
  assert.equal(emptyPetEntry("/home", undefined, moved.getSnapshot(), idle, moved.getEntrySnapshot().pending), "open");
  family = []; lost = true;
  const pendingFor = (key: string) => moved.getEntrySnapshot().key !== key || moved.getEntrySnapshot().pending;
  assert.equal(emptyPetEntry("/community", undefined, moved.getSnapshot(), idle, pendingFor("/community|")), "checking", "주소가 바뀐 첫 렌더링");
  const toCommunity = moved.enter("/community|");
  assert.equal(emptyPetEntry("/community", undefined, moved.getSnapshot(), idle, pendingFor("/community|")), "checking", "이전 아이를 다시 확인하는 중");
  release(); await toCommunity;
  assert.equal(emptyPetEntry("/community", undefined, moved.getSnapshot(), idle, pendingFor("/community|")), "welcome");

  // 주소로 연 아이에 접근할 수 없으면 남은 아이를 확인해 0마리면 첫 선택, 남았으면 기존 안내
  let remaining: ServerPet[] = [];
  const { selection } = selectionWith(async () => remaining, async () => { throw error("FORBIDDEN"); });
  await selection.resolve("9");
  assert.equal(selection.getSnapshot().status, "forbidden");
  assert.equal(emptyPetEntry("/pets/9/diary", "9", selection.getSnapshot(), selection.getRecheckSnapshot()), "open", "확인 전에는 기존 상태 화면");
  selection.checkRemaining();
  await new Promise((done) => setImmediate(done));
  assert.equal(emptyPetEntry("/pets/9/diary", "9", selection.getSnapshot(), selection.getRecheckSnapshot()), "welcome");
  remaining = [pet("2")];
  await selection.resolve("8"); selection.checkRemaining();
  await new Promise((done) => setImmediate(done));
  assert.equal(emptyPetEntry("/pets/8/diary", "8", selection.getSnapshot(), selection.getRecheckSnapshot()), "open");
});

test("#626-S4 등록·참여한 아이는 접근을 확인하고 선택을 저장하며, 마지막 아이를 잃으면 다음 진입에서 0마리 가드가 다시 걸린다", async () => {
  let pets = [pet("5")];
  let reachable = true;
  const { selection, puts } = selectionWith(async () => pets, async (id) => { if (!reachable) throw error("FORBIDDEN"); return pet(id); });
  assert.equal(await selection.completeSetup("5"), "saved");
  assert.deepEqual(puts, ["5"], "완료한 아이만 계정 선택으로 저장");

  // 선택 저장이 끝나기 전에는 홈으로 가지 않고, 저장만 실패하면 접근 확인 없이 저장만 다시 시도한다
  let saving: { finish: () => void; fail: () => void } | null = null;
  let gets = 0;
  const slow = selectionWith(async () => [pet("7")], async (id) => { gets++; return pet(id); },
    () => new Promise((finish, reject) => { saving = { finish: () => finish(), fail: () => reject(error("REQUEST_FAILED")) }; }));
  let result: string | null = null;
  void slow.selection.completeSetup("7").then((value) => { result = value; });
  await settle();
  assert.equal(result, null, "저장 응답 전에는 결과를 내지 않음");
  saving!.fail(); await settle();
  assert.equal(result, "unsaved");
  void slow.selection.retrySetupSave("7").then((value) => { result = value; });
  await settle(); saving!.finish(); await settle();
  assert.equal(result, "saved");
  assert.deepEqual([gets, slow.puts], [1, ["7", "7"]], "등록·참여와 접근 확인은 다시 보내지 않음");

  // 삭제 화면이 접근 상실을 알린 경우
  pets = []; reachable = false;
  selection.denyAccess("5");
  await selection.resolve();
  assert.equal(selection.getSnapshot().status, "empty");

  // 다른 기기에서 가족에서 빠져 이번 세션이 모르는 경우도 기억한 아이 확인 실패 뒤 목록을 다시 본다
  const other = selectionWith(async () => pets, async (id) => { if (!reachable) throw error("FORBIDDEN"); return pet(id); });
  reachable = true; pets = [pet("6")];
  await other.selection.resolve("6");
  reachable = false; pets = [];
  await other.selection.resolve();
  assert.equal(other.selection.getSnapshot().status, "empty");
  assert.deepEqual(other.puts, [], "복원·재확인은 저장하지 않음");
});
