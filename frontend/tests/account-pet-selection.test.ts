import test from "node:test";
import assert from "node:assert/strict";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createPetSelectionApi, type AccountPetSelection } from "../features/pet/api/petSelectionApi.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import { createServerPetSelection, type AccountSelectionSource } from "../features/pet/utils/serverPetSelection.ts";
import type { ServerPet } from "../features/pet/types/ServerPet.ts";

// 시나리오는 docs/pet/home-entry.md(#626)에 있다. 계정 공통 마지막 선택의 복원과 저장을 확인한다.

const pet = (id: string): ServerPet => ({ id, name: "친구", tag: "tag", species: "CAT", mode: "ACTIVE", accessRole: "OWNER", birthday: null, birthYear: null, ageByYear: null, profilePhoto: null });
function deferred<T>() {
  let resolve!: (value: T) => void, reject!: (cause: unknown) => void;
  const promise = new Promise<T>((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}
function hint() {
  const values = new Map<string, string>();
  return createPetSelectionHint(() => ({ getItem: (key) => values.get(key) ?? null, setItem: (key, value) => { values.set(key, value); }, removeItem: (key) => { values.delete(key); } }));
}
function source(remembered: AccountPetSelection, pets: ServerPet[] = []) {
  const puts: [string, number][] = [];
  let gets = 0;
  const account: AccountSelectionSource = {
    get: async () => { gets++; return remembered; },
    put: async (petId, version) => { puts.push([petId, version]); remembered = { petId, version: version + 1 }; return remembered; },
    list: async () => pets,
  };
  return { account, puts, gets: () => gets, set: (next: AccountPetSelection) => { remembered = next; } };
}
const error = (code: string) => new ApplicationError(code, code);

test("#626-S1 명시적 대상 없이 들어오면 계정의 마지막 선택을 서버 재확인 후 복원하고, 힌트·복원·URL 표시로는 저장하지 않는다", async () => {
  let body: unknown = null;
  const api = createPetSelectionApi(createApiClient({ fetch: async (_, init) => {
    if (init?.method === "PUT") { body = JSON.parse(String(init.body)); return Response.json({ petId: 3, version: 5 }); }
    return Response.json({ petId: null, version: 0 });
  } }));
  assert.deepEqual(await api.get(), { petId: null, version: 0 });
  assert.deepEqual(await api.put("3", 4), { petId: "3", version: 5 });
  assert.deepEqual(body, { petId: 3, version: 4 }, "본문의 petId는 숫자, memberId는 보내지 않음");

  const browser = hint(); browser.write("a", "1");
  const server = source({ petId: "2", version: 4 });
  const confirmed: string[] = [];
  const selection = createServerPetSelection("a", async (id) => { confirmed.push(id); return pet(id); }, browser, () => assert.fail(), () => true, Date.now, server.account);
  await selection.resolve(undefined, true);
  assert.equal(selection.getSnapshot().pet?.id, "2", "브라우저 힌트가 아니라 계정 선택을 복원");
  assert.deepEqual(confirmed, ["2"], "복원한 아이도 접근을 다시 확인");
  await selection.resolve("5");
  assert.equal(selection.getSnapshot().pet?.id, "5");
  assert.deepEqual(server.puts, [], "복원·URL 표시·새로고침은 선택을 저장하지 않음");
  assert.equal(await selection.confirmForHome("3"), true);
  await new Promise((done) => setImmediate(done));
  assert.deepEqual(server.puts, [["3", 4]], "명시적 선택만 마지막으로 읽은 version으로 저장");
  assert.deepEqual(selection.getSaveSnapshot(), { status: "idle" });
});

test("#626-S1 기억한 아이가 없거나 접근을 잃으면 1마리만 연결하고 여러 마리는 관리에서 고르게 하며, 조회 실패는 재시도로 남긴다", async () => {
  const one = source({ petId: null, version: 0 }, [pet("7")]);
  const single = createServerPetSelection("a", async (id) => pet(id), hint(), () => assert.fail(), () => true, Date.now, one.account);
  await single.resolve();
  assert.equal(single.getSnapshot().pet?.id, "7"); assert.deepEqual(one.puts, [], "자동 연결은 저장하지 않음");

  const many = source({ petId: null, version: 0 }, [pet("7"), pet("8")]);
  const several = createServerPetSelection("a", async () => assert.fail("첫 아이를 임의로 조회하지 않음"), hint(), () => assert.fail(), () => true, Date.now, many.account);
  await several.resolve();
  assert.equal(several.getSnapshot().status, "unselected");

  const lost = source({ petId: "9", version: 2 }, [pet("7")]);
  const revoked = createServerPetSelection("a", async (id) => { if (id === "9") throw error("FORBIDDEN"); return pet(id); }, hint(), () => assert.fail(), () => true, Date.now, lost.account);
  await revoked.resolve();
  assert.equal(revoked.getSnapshot().pet?.id, "7", "접근을 잃은 기억 대신 남은 1마리");

  let failing = true;
  const flaky: AccountSelectionSource = { ...one.account, get: async () => { if (failing) throw error("REQUEST_FAILED"); return { petId: "7", version: 1 }; } };
  const retried = createServerPetSelection("a", async (id) => pet(id), hint(), () => assert.fail(), () => true, Date.now, flaky);
  await retried.resolve();
  assert.equal(retried.getSnapshot().status, "error", "통신 실패를 선택 없음이나 0마리로 바꾸지 않음");
  failing = false; await retried.resolve();
  assert.equal(retried.getSnapshot().pet?.id, "7");
});

test("#626-S5 저장 통신 실패는 화면을 유지하고 다시 시도를 알리며, 409는 최신 version만 읽고 자동 재전송하지 않고, 403·404는 접근 상실로 정리한 뒤 남은 아이를 다시 확인한다", async () => {
  const outcomes: (Error | null)[] = [];
  const puts: [string, number][] = [];
  let version = 1, lists = 0;
  let listed: () => Promise<ServerPet[]> = async () => [];
  const account: AccountSelectionSource = {
    get: async () => ({ petId: "1", version }),
    put: async (petId, expected) => { puts.push([petId, expected]); const next = outcomes.shift(); if (next) throw next; return { petId, version: expected + 1 }; },
    list: () => { lists++; return listed(); },
  };
  const lost: (string | null)[] = [];
  const denied = new Set<string>();
  const selection = createServerPetSelection("a", async (id) => { if (denied.has(id)) throw error("FORBIDDEN"); return pet(id); }, hint(), () => assert.fail(), () => true, Date.now, account);
  selection.subscribeAccess((type, petId) => { if (type === "pet-access-lost") lost.push(petId); });
  const settle = () => new Promise((done) => setImmediate(done));

  outcomes.push(error("REQUEST_FAILED"));
  await selection.confirmForHome("1"); await settle();
  assert.deepEqual(selection.getSaveSnapshot(), { status: "failed", petId: "1" });
  assert.equal(selection.getSnapshot().pet?.id, "1", "저장 실패에도 확인된 아이를 유지");
  selection.retrySave(); await settle();
  assert.deepEqual(selection.getSaveSnapshot(), { status: "idle" });

  outcomes.push(error("CONFLICT")); version = 9;
  await selection.confirmForHome("2"); await settle();
  assert.deepEqual(selection.getSaveSnapshot(), { status: "failed", petId: "2" });
  const afterConflict = puts.length;
  await settle();
  assert.equal(puts.length, afterConflict, "409 뒤 자동으로 다시 보내지 않음");
  selection.retrySave(); await settle();
  assert.deepEqual(puts.at(-1), ["2", 9], "다시 시도는 다시 읽은 최신 version으로");

  outcomes.push(error("FORBIDDEN"));
  await selection.confirmForHome("3"); await settle();
  assert.equal(selection.getSnapshot().status, "forbidden", "저장 FORBIDDEN은 그 아이의 화면을 정리");
  assert.equal(selection.getSnapshot().pet, null);
  assert.deepEqual(selection.getSaveSnapshot(), { status: "idle" }, "접근 상실은 저장 재시도로 남기지 않음");
  assert.equal(lists, 1, "거절 직후 접근 가능 목록을 다시 읽음");
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "done", remaining: 0 }, "0마리면 최초 설정으로 보낼 수 있게 알림");

  listed = async () => { throw error("REQUEST_FAILED"); };
  outcomes.push(error("NOT_FOUND"));
  await selection.confirmForHome("3"); await settle();
  assert.equal(selection.getSnapshot().status, "missing");
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "failed" }, "목록 재조회 실패는 차단한 채 다시 불러오기로 남김");
  listed = async () => [pet("7")];
  selection.retryRecheck(); await settle();
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "done", remaining: 1 });
  assert.equal(selection.getSnapshot().status, "missing", "남은 아이로 몰래 바꾸지 않음");
  assert.deepEqual(lost, ["3", "3"]);

  // 홈 전환이 목록 응답보다 먼저 끝나 같은 아이를 다시 확인해도, 진행 중인 재조회를 버리지 않는다
  const late = deferred<ServerPet[]>();
  listed = () => late.promise;
  outcomes.push(error("FORBIDDEN"));
  await selection.confirmForHome("5"); await settle();
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "checking" });
  denied.add("5");
  await selection.resolve("5", true);
  assert.equal(selection.getSnapshot().status, "forbidden");
  late.resolve([]); await settle();
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "done", remaining: 0 }, "같은 아이 재확인 뒤 도착한 목록으로 0마리 안내");
  await selection.resolve("5");
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "done", remaining: 0 }, "같은 탭 복귀로 같은 아이를 다시 확인해도 결과 유지");
  await selection.resolve("1");
  assert.deepEqual(selection.getRecheckSnapshot(), { status: "idle" }, "다른 아이로 바뀌면 이전 결과를 쓰지 않음");

  let expired = 0;
  let reads = 0;
  // 저장 전 version 읽기는 성공하고, 409 뒤 다시 읽을 때 세션이 끝난다
  const reloadLost: AccountSelectionSource = { ...account, get: async () => { if (reads++ > 0) throw error("UNAUTHORIZED"); return { petId: null, version: 0 }; }, put: async () => { throw error("CONFLICT"); } };
  const conflicted = createServerPetSelection("b", async (id) => pet(id), hint(), () => { expired++; }, () => true, Date.now, reloadLost);
  await conflicted.confirmForHome("4"); await settle();
  assert.equal(reads, 2, "PUT 409 뒤 version을 다시 읽음");
  assert.equal(expired, 1, "409 뒤 version 재조회의 401은 로그인 복구");
  assert.equal(conflicted.getSnapshot().status, "session-lost");
  assert.deepEqual(conflicted.getSaveSnapshot(), { status: "idle" });
});

test("#626-S5 [동시성] 새 선택·세션 만료 뒤 늦게 끝난 이전 저장은 현재 상태를 바꾸지 못하고, 저장 중 401은 세션을 차단한다", async () => {
  const pending: ReturnType<typeof deferred<AccountPetSelection>>[] = [];
  const account: AccountSelectionSource = {
    get: async () => ({ petId: null, version: 0 }),
    put: () => { const next = deferred<AccountPetSelection>(); pending.push(next); return next.promise; },
    list: async () => [],
  };
  let lost = 0;
  const selection = createServerPetSelection("a", async (id) => pet(id), hint(), () => { lost++; }, () => true, Date.now, account);
  const settle = () => new Promise((done) => setImmediate(done));
  await selection.confirmForHome("1"); await settle();
  await selection.confirmForHome("2"); await settle();
  pending[1].resolve({ petId: "2", version: 1 }); await settle();
  pending[0].reject(error("REQUEST_FAILED")); await settle();
  assert.deepEqual(selection.getSaveSnapshot(), { status: "idle" }, "이전 선택의 늦은 실패가 새 선택의 저장 결과를 덮지 않음");

  await selection.confirmForHome("3"); await settle();
  pending[2].reject(error("UNAUTHORIZED")); await settle();
  assert.equal(lost, 1); assert.equal(selection.getSnapshot().status, "session-lost");

  const other = createServerPetSelection("b", async (id) => pet(id), hint(), () => assert.fail(), () => true, Date.now, account);
  await other.confirmForHome("4"); await settle();
  other.dispose();
  pending[3].reject(error("REQUEST_FAILED")); await settle();
  assert.deepEqual(other.getSaveSnapshot(), { status: "idle" }, "계정이 바뀐 뒤 끝난 저장은 표시하지 않음");
});
