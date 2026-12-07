import { createSessionEntry } from "../features/member/utils/sessionEntry.ts";
import { emptyWorkspace } from "../features/shell/types/workspace.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import test from "node:test";
import { setImmediate } from "node:timers/promises";
import assert from "node:assert/strict";
import { createAccessiblePetApi } from "../features/pet/api/accessiblePetApi.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import { createServerPetSelection } from "../features/pet/utils/serverPetSelection.ts";
import type { ServerPet } from "../features/pet/types/ServerPet.ts";
import { serverPetSpeciesName } from "../features/pet/types/petSpecies.ts";
import { petSpeciesName } from "../features/shell/utils/presentation.ts";

const pet = (id: string, mode: ServerPet["mode"] = "ACTIVE"): ServerPet => ({ id, name: "가족의 친구", tag: "tag", species: "CAT", mode, accessRole: "FAMILY", birthday: null, birthYear: 2020, ageByYear: 6, profilePhoto: null });
function deferred<T>() {
  let resolve!: (value: T) => void, reject!: (cause: unknown) => void;
  const promise = new Promise<T>((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}
function hints() {
  const values = new Map<string, string>();
  const hint = createPetSelectionHint(() => ({ getItem: (key) => values.get(key) ?? null, setItem: (key, value) => { values.set(key, value); }, removeItem: (key) => { values.delete(key); } }));
  return { hint, values };
}

test("#400-S1 #916-S1 공통 API의 숫자 ID와 사진 URL을 검증하고(가족도 사진 URL을 받는다) 잘못된 응답·요청은 거부한다", async () => {
  let dto: unknown = { petId: 1, ...pet("1") };
  let calls = 0, httpStatus = 200;
  const api = createAccessiblePetApi(createApiClient({ fetch: async () => { calls++; return Response.json(dto, { status: httpStatus }); } }));
  const first = await api.get("1");
  assert.equal(first.id, "1"); assert.equal(first.accessRole, "FAMILY");
  const owner = { ...(dto as object), accessRole: "OWNER", profilePhoto: { assetId: 2, contentUrl: "/api/v1/pets/1/profile-photo/2/content", thumbnailUrl: "/api/v1/pets/1/profile-photo/2/thumbnail" } };
  dto = [owner];
  assert.equal((await api.list())[0].profilePhoto?.assetId, "2");
  // #916-S1 가족도 같은 인증 사진 주소를 받아 프로필 사진을 본다
  dto = { ...owner, accessRole: "FAMILY" };
  assert.equal((await api.get("1")).profilePhoto?.thumbnailUrl, "/api/v1/pets/1/profile-photo/2/thumbnail");
  for (const invalid of [{ ...owner, petId: Number.MAX_SAFE_INTEGER + 1 }, { ...owner, petId: "1" }, { ...owner, profilePhoto: { ...owner.profilePhoto, assetId: Number.MAX_SAFE_INTEGER + 1 } }, { ...owner, profilePhoto: { ...owner.profilePhoto, thumbnailUrl: "https://invalid.example/image" } }, { ...owner, petId: 3 }]) {
    dto = invalid; await assert.rejects(api.get("1"));
  }
  const before = calls;
  await assert.rejects(api.get("../1")); assert.equal(calls, before, "잘못된 입력은 외부 요청 금지");
  for (const [status, code] of [[401, "UNAUTHORIZED"], [403, "FORBIDDEN"], [404, "NOT_FOUND"], [503, "REQUEST_FAILED"]] as const) {
    httpStatus = status; dto = { code: "SERVER_SPECIFIC_CODE", message: "거절" };
    for (const request of [() => api.get("1"), () => api.list()]) {
      await assert.rejects(request(), (cause: unknown) => cause instanceof ApplicationError && cause.code === code && !("status" in cause));
    }
  }
});

test("#85-S18 공용 API에서 기존 유형과 새 유형의 표시 이름을 함께 읽는다", async () => {
  let response = [
    { ...pet("1"), petId: 1, species: "OTHER" },
    { ...pet("2"), petId: 2, species: "BIRD" },
    { ...pet("3"), petId: 3, species: "CUSTOM", customSpeciesName: "저빌" },
  ];
  const api = createAccessiblePetApi(createApiClient({ fetch: async () => Response.json(response) }));
  assert.deepEqual((await api.list()).map(serverPetSpeciesName), ["그 외", "새", "저빌"]);
  for (const customSpeciesName of [undefined, "\u00a0\u3000\ufeff", "저빌\u2028친구", "가".repeat(101)]) {
    response = [{ ...pet("4"), petId: 4, species: "CUSTOM", customSpeciesName }];
    await assert.rejects(api.list(), (cause: unknown) =>
      cause instanceof ApplicationError && cause.code === "INVALID_RESPONSE");
  }
  assert.equal(petSpeciesName({ species: "OTHER" }), "그 외");
  assert.equal(petSpeciesName({ species: "OTHER", speciesDetail: "토끼" }), "토끼");
});

test("#400-S2 저장 힌트보다 URL이 우선하고 확인 후에만 복구하며 첫 아이를 자동 선택하지 않는다", async () => {
  const { hint, values } = hints(); hint.write("a", "1");
  const response = deferred<ServerPet>();
  const selection = createServerPetSelection("a", () => response.promise, hint, () => assert.fail());
  const pending = selection.resolve("2");
  assert.equal(selection.getSnapshot().status, "loading"); assert.equal(selection.getSnapshot().pet, null);
  response.resolve(pet("2", "GARDEN")); await pending;
  assert.equal(selection.getSnapshot().pet?.mode, "GARDEN"); assert.equal(hint.read("a"), "2");
  assert.deepEqual([...values.values()].map((v) => Object.keys(JSON.parse(v)).sort()), [["accountId", "petId", "source"]]);
  assert.equal(hint.read("b"), null);
  const reopened = createServerPetSelection("a", async (id) => pet(id), hint, () => assert.fail());
  await reopened.resolve(); assert.equal(reopened.getSnapshot().pet?.id, "2");
  const noHint = createServerPetSelection("b", async () => { assert.fail("첫 아이를 임의 조회하지 않음"); }, hint, () => assert.fail());
  await noHint.resolve(); assert.equal(noHint.getSnapshot().status, "unselected");
  const blocked = createPetSelectionHint(() => { throw Error("blocked"); });
  const withoutStorage = createServerPetSelection("a", async (id) => pet(id), blocked, () => assert.fail());
  await withoutStorage.resolve("3"); assert.equal(withoutStorage.getSnapshot().pet?.id, "3");
});

test("#400-S2 선택 버튼의 확인 결과는 같은 세대·아이의 홈 전환 한 번만 이어 쓴다", async () => {
  const { hint } = hints(); let calls = 0, timestamp = 100, validSession = true;
  const selection = createServerPetSelection("a", async (id) => { calls++; return pet(id); }, hint, () => assert.fail(), () => validSession, () => timestamp);
  await selection.confirmForHome("1");
  selection.cancel(); // 경로 변경의 effect cleanup은 방금 확인한 결과를 폐기하지 않는다.
  await selection.resolve("1", true);
  assert.equal(calls, 1, "버튼→홈 경로의 접근 조회는 한 번");
  assert.equal(selection.getSnapshot().status, "ready");
  await selection.resolve("1", true); assert.equal(calls, 2, "한 번 사용한 결과는 다시 이어 쓰지 않음");
  await selection.confirmForHome("1");
  await selection.resolve("2", true); assert.equal(calls, 4, "다른 URL 아이는 재조회");
  await selection.confirmForHome("1");
  await selection.resolve("1"); assert.equal(calls, 6, "포커스 재확인은 항상 재조회");
  await selection.confirmForHome("1"); timestamp += 5000;
  await selection.resolve("1", true); assert.equal(calls, 8, "5초가 지난 결과는 재확인");
  const reopened = createServerPetSelection("a", async (id) => { calls++; return pet(id); }, hint, () => assert.fail());
  await reopened.resolve("1", true); assert.equal(calls, 9, "새로고침·직접 URL에는 일회성 결과가 없음");
  await selection.confirmForHome("1"); validSession = false;
  assert.equal(await selection.resolve("1", true), false);
  assert.equal(calls, 10, "다른 인증 세대로 결과를 전달하지 않음");
});

test("#400-S3 URL의 접근 거절은 대체하지 않고 힌트 거절·404·통신 실패를 구분한다", async () => {
  const { hint } = hints(); hint.write("a", "1");
  let status = 403;
  const selection = createServerPetSelection("a", async () => { throw new ApplicationError(status === 403 ? "FORBIDDEN" : status === 404 ? "NOT_FOUND" : "REQUEST_FAILED", "error"); }, hint, () => assert.fail());
  await selection.resolve("2"); assert.equal(selection.getSnapshot().status, "forbidden"); assert.equal(selection.getSnapshot().pet, null);
  hint.write("a", "1"); await selection.resolve(); assert.equal(selection.getSnapshot().status, "unselected");
  status = 404; await selection.resolve("2"); assert.equal(selection.getSnapshot().status, "missing");
  status = 503; await selection.resolve("2"); assert.equal(selection.getSnapshot().status, "error");
});

test("#400-S4 지연 성공·403은 최신 접근 결과나 다른 아이를 덮어쓰지 못한다", async () => {
  const { hint } = hints(); const requests: ReturnType<typeof deferred<ServerPet>>[] = [];
  const selection = createServerPetSelection("a", () => { const pending = deferred<ServerPet>(); requests.push(pending); return pending.promise; }, hint, () => assert.fail());
  const first = selection.confirm("1"), second = selection.confirm("2");
  requests[1].resolve(pet("2")); await second;
  requests[0].resolve(pet("1")); await first; assert.equal(selection.getSnapshot().pet?.id, "2");
  const old = selection.confirm("1"), newer = selection.confirm("1");
  requests[3].resolve(pet("1", "GARDEN")); await newer;
  requests[2].reject(new ApplicationError("FORBIDDEN", "denied")); await old;
  assert.equal(selection.getSnapshot().pet?.mode, "GARDEN");
  const revoked = selection.confirm("1"); requests[4].reject(new ApplicationError("FORBIDDEN", "denied")); await revoked;
  assert.equal(selection.getSnapshot().status, "forbidden");
  const verified = selection.confirm("1"); requests[5].resolve(pet("1")); await verified;
  assert.equal(selection.getSnapshot().status, "ready", "새로운 서버 재확인으로만 복구");
  const staleDenial = selection.confirm("1"), reconfirming = selection.confirm("1");
  requests[6].reject(new ApplicationError("FORBIDDEN", "old denial")); await staleDenial;
  requests[7].resolve(pet("1")); await reconfirming;
  assert.equal(selection.getSnapshot().status, "ready", "이전 403이 먼저 도착해도 최신 재확인이 영구 로딩에 빠지지 않음");
});

test("#400-S5 다른 아이 확인 후의 401도 세션을 차단하며 중복 알림과 이전 계정 응답을 버린다", async () => {
  const { hint } = hints(); let lost = 0;
  const responses: ReturnType<typeof deferred<ServerPet>>[] = [];
  const selection = createServerPetSelection("a", () => { const r = deferred<ServerPet>(); responses.push(r); return r.promise; }, hint, () => { lost++; });
  const a = selection.confirm("1"), b = selection.confirm("2"), c = selection.confirm("3");
  responses[2].resolve(pet("3")); await c;
  responses[0].reject(new ApplicationError("UNAUTHORIZED", "expired")); await a;
  responses[1].reject(new ApplicationError("UNAUTHORIZED", "expired")); await b;
  assert.equal(lost, 1); assert.equal(selection.getSnapshot().status, "session-lost"); assert.equal(hint.read("a"), null);
  const late = deferred<ServerPet>();
  const oldAccount = createServerPetSelection("a", () => late.promise, hint, () => assert.fail());
  const pending = oldAccount.confirm("1"); oldAccount.dispose(); late.resolve(pet("1")); await pending;
  assert.notEqual(oldAccount.getSnapshot().status, "ready"); assert.equal(hint.read("a"), null);
  for (const outcome of ["success", "401"] as const) {
    const account = { id: "a", email: "a@example.com", nickname: "가족" };
    const entry = createSessionEntry({ auth: { current: async () => account, sessionSource: () => "http", signOut: async () => undefined },
      workspace: { load: async () => emptyWorkspace() }, life: { registerMember: async () => ({ status: "ACTIVE" }) } });
    await entry.restore();
    const generation = entry.getSnapshot().sessionGeneration;
    const delayed = deferred<ServerPet>();
    const previousSession = createServerPetSelection("a", () => delayed.promise, hint, () => assert.fail("이전 세션이 새 로그인에 영향 금지"), () => entry.isHttpSessionCurrent("a", generation));
    const request = previousSession.confirm("1");
    await entry.authenticate(account); // 같은 계정도 새 인증 세대다. React unmount 전 상태를 재현한다.
    if (outcome === "success") delayed.resolve(pet("1"));
    else delayed.reject(new ApplicationError("UNAUTHORIZED", "old"));
    await request;
    assert.notEqual(previousSession.getSnapshot().status, "ready", outcome);
    assert.equal(hint.read("a"), null, outcome);
    assert.equal(entry.getSnapshot().account?.id, "a");
    entry.cancel();
    assert.equal(entry.isHttpSessionCurrent("a", entry.getSnapshot().sessionGeneration), false);
  }
});

test("#85-S20 모드 저장 후 현재 선택만 다시 읽고 실패한 조회를 재시도한다", async () => {
  const { hint } = hints();
  hint.write("a", "1");
  const reads: string[] = [];
  let fail = false;
  const selection = createServerPetSelection("a", async (id) => {
    reads.push(id);
    if (fail) throw new Error("offline");
    return pet(id, reads.length === 1 ? "ACTIVE" : "GARDEN");
  }, hint, () => assert.fail());

  await selection.resolve();
  assert.equal(await selection.refreshIfCurrent("2"), "done");
  assert.deepEqual(reads, ["1"]);
  assert.equal(hint.read("a"), "1");

  fail = true;
  assert.equal(await selection.refreshIfCurrent("1"), "retry");
  assert.equal(selection.getSnapshot().status, "error");
  fail = false;
  assert.equal(await selection.refreshIfCurrent("1"), "done");
  assert.deepEqual(reads, ["1", "1", "1"]);
  assert.equal(selection.getSnapshot().pet?.mode, "GARDEN");
  assert.equal(hint.read("a"), "1");
});

test("#85-S20 모드 재조회 도중 선택이 바뀌면 늦은 응답을 적용하지 않는다", async () => {
  const { hint } = hints();
  const delayed = deferred<ServerPet>();
  let pending = false;
  const selection = createServerPetSelection("a", async (id) => {
    if (id === "1" && pending) return delayed.promise;
    return pet(id);
  }, hint, () => assert.fail());

  await selection.resolve("1");
  pending = true;
  const refresh = selection.refreshIfCurrent("1");
  await selection.confirm("2");
  delayed.resolve(pet("1", "GARDEN"));
  await refresh;
  assert.equal(selection.getSnapshot().pet?.id, "2");
  assert.equal(hint.read("a"), "2");
});

test("#85-S20 [동시성] 포커스가 같은 아이의 모드 재조회를 앞지르면 최신 결과로 재시도 여부를 정한다", async () => {
  const { hint } = hints();
  const fromSave = deferred<ServerPet>();
  const fromFocus = deferred<ServerPet>();
  const reads = [Promise.resolve(pet("1")), fromSave.promise, fromFocus.promise, Promise.resolve(pet("1", "GARDEN"))];
  const selection = createServerPetSelection("a", () => reads.shift()!, hint, () => assert.fail());

  await selection.resolve("1");
  let settled = false;
  const refresh = selection.refreshIfCurrent("1").then((result) => {
    settled = true;
    return result;
  });
  const focus = selection.resolve();
  fromSave.resolve(pet("1", "GARDEN"));
  await setImmediate();

  assert.equal(settled, false, "포커스 조회가 처리 중이면 저장 화면을 닫지 않는다");
  assert.equal(selection.getSnapshot().status, "loading");
  fromFocus.reject(new Error("offline"));
  assert.equal(await focus, false);
  assert.equal(await refresh, "retry");
  assert.equal(selection.getSnapshot().status, "error");

  assert.equal(await selection.refreshIfCurrent("1"), "done");
  assert.equal(selection.getSnapshot().pet?.mode, "GARDEN");
  assert.equal(reads.length, 0, "조회 실패 뒤 명시적 재시도에서만 다시 읽는다");
});

test("#85-S22 모드 재조회 중 세션이 만료되면 이전 저장 흐름을 종료한다", async () => {
  const { hint } = hints();
  let expired = false;
  let sessionLost = 0;
  const selection = createServerPetSelection("a", async (id) => {
    if (expired) throw new ApplicationError("UNAUTHORIZED", "로그인 필요");
    return pet(id);
  }, hint, () => { sessionLost += 1; });

  await selection.resolve("1");
  expired = true;
  assert.equal(await selection.refreshIfCurrent("1"), "inactive");
  assert.equal(selection.getSnapshot().status, "session-lost");
  assert.equal(hint.read("a"), null);
  assert.equal(sessionLost, 1);
});

test("#85-S22 화면 이탈로 모드 재조회가 취소되면 늦은 응답을 기다리거나 표시하지 않는다", async () => {
  const { hint } = hints();
  const delayed = deferred<ServerPet>();
  const reads = [Promise.resolve(pet("1")), delayed.promise, Promise.resolve(pet("2"))];
  const selection = createServerPetSelection("a", () => reads.shift()!, hint, () => assert.fail());
  await selection.resolve("1");

  const refresh = selection.refreshIfCurrent("1");
  selection.cancel();
  assert.equal(await refresh, "inactive");
  await selection.resolve("2");
  delayed.resolve(pet("1", "GARDEN"));
  await setImmediate();
  assert.equal(selection.getSnapshot().pet?.id, "2");
});

test("#85-S27 삭제한 대상의 늦은 응답을 버리고 다른 반려동물 선택을 유지한다", async () => {
  const { hint } = hints();
  const responses: ReturnType<typeof deferred<ServerPet>>[] = [];
  const selection = createServerPetSelection("a", () => {
    const response = deferred<ServerPet>();
    responses.push(response);
    return response.promise;
  }, hint, () => assert.fail());

  const first = selection.confirm("1");
  responses[0].resolve(pet("1"));
  await first;
  const late = selection.confirm("1");
  selection.denyAccess("1");
  responses[1].resolve(pet("1"));
  assert.equal(await late, false);
  assert.equal(hint.read("a"), null);
  assert.equal(selection.getSnapshot().status, "forbidden");

  const oldSelection = selection.confirm("1");
  responses[2].resolve(pet("1"));
  await oldSelection;
  const newSelection = selection.confirm("2");
  selection.denyAccess("1");
  assert.equal(hint.read("a"), null);
  responses[3].resolve(pet("2"));
  assert.equal(await newSelection, true);
  selection.denyAccess("1");
  assert.equal(hint.read("a"), "2");
  assert.equal(selection.getSnapshot().pet?.id, "2");
});
