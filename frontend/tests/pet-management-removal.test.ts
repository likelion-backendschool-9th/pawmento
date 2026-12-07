import assert from "node:assert/strict";
import test from "node:test";

import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import { createPetRemovalFlow, lostListUnconfirmed, recheckSelectionAfterRemoval, selectionUnconfirmed } from "../features/pet/utils/petManagementRemoval.ts";
import { emptyPetEntry } from "../features/pet/utils/emptyPetEntry.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import { createServerPetSelection, type AccountSelectionSource } from "../features/pet/utils/serverPetSelection.ts";
import { createSelectionRuns, entryCheckPending } from "../features/pet/utils/selectionRuns.ts";
import type { ServerPet } from "../features/pet/types/ServerPet.ts";

type Actions = Parameters<ReturnType<typeof createPetRemovalFlow>["checkLatest"]>[0];

function removalFixture() {
  const effects: string[] = [];
  const actions: Actions = {
    isCurrent: () => true,
    hasFamily: async () => false,
    confirm: () => true,
    confirmLast: async (kind) => { effects.push(`마지막 확인창 ${kind}`); return true; },
    listAccessiblePetIds: async () => ["42", "7"],
    deletePet: async () => { effects.push("DELETE"); },
    getManagedPet: async () => { effects.push("관리 상세 조회"); },
    getAccessiblePet: async () => { effects.push("공통 조회"); },
    denyAccess: () => { effects.push("접근 무효화"); },
    holdList: () => { effects.push("목록 확인 대기"); },
    closeCard: () => { effects.push("카드 빼기"); },
    onRemoved: (destination) => { effects.push(destination === "/pets" ? "목록으로 이동" : "첫 시작 화면으로 이동"); },
    onReload: () => { effects.push("목록 새로고침"); },
    setBusy: (busy) => { effects.push(busy ? "요청 중" : "요청 종료"); },
    setPreviewError: () => {},
    setFailure: (error) => { if (error) effects.push(error.status); },
  };
  return { actions, effects, flow: createPetRemovalFlow(), pet: { id: "42", name: "콩이" } };
}

test("#85-S23 확인을 취소하면 삭제하지 않고 확정한 요청은 한 번만 전송한다", async () => {
  const { actions, effects, flow, pet } = removalFixture();
  let confirmed = false;
  let confirmations = 0;
  actions.confirm = (message) => {
    assert.match(message, /콩이/);
    assert.match(message, /함께하는 가족이 없어요/);
    confirmations++;
    return confirmed;
  };

  await flow.remove(pet, actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "요청 종료"]);

  const started = Promise.withResolvers<void>();
  const response = Promise.withResolvers<void>();
  actions.deletePet = async () => {
    effects.push("DELETE");
    started.resolve();
    return response.promise;
  };
  confirmed = true;
  const removal = flow.remove(pet, actions);
  await started.promise;
  await flow.remove(pet, actions);
  await flow.checkLatest(actions);

  assert.equal(confirmations, 2);
  assert.deepEqual(effects, ["요청 중", "DELETE"]);

  response.resolve();
  await removal;
  assert.deepEqual(effects, ["요청 중", "DELETE", "목록 확인 대기", "접근 무효화", "카드 빼기", "목록으로 이동", "요청 종료"]);
});

test("#85-S25 권한 오류는 실패로 표시하고, 대상 없음(404)이면 목록을 붙잡고 그 카드를 빼며, 바뀐 세션에 이전 응답을 적용하지 않는다", async () => {
  const failures = [[401, "login-required"], [403, "forbidden"], [404, "missing"]] as const;
  for (const [status, failure] of failures) {
    const { actions, effects, flow, pet } = removalFixture();
    const api = createPetManagementApi(createApiClient({
      fetch: async () => Response.json({ message: "요청을 완료하지 못했어요." }, { status }),
    }));
    actions.deletePet = () => api.remove("42");
    await flow.remove(pet, actions);
    assert.deepEqual(effects, status === 404
      ? ["요청 중", "목록 확인 대기", "접근 무효화", "카드 빼기", failure, "요청 종료"]
      : ["요청 중", failure, "요청 종료"], `DELETE status=${status}`);
  }

  for (const status of [204, 404]) {
    const { actions, effects, flow, pet } = removalFixture();
    const started = Promise.withResolvers<void>();
    const response = Promise.withResolvers<Response>();
    const api = createPetManagementApi(createApiClient({
      fetch: async () => {
        started.resolve();
        return response.promise;
      },
    }));
    let sameSession = true;
    actions.isCurrent = () => sameSession;
    actions.deletePet = () => api.remove("42");
    const removal = flow.remove(pet, actions);
    await started.promise;
    sameSession = false;
    response.resolve(new Response(null, { status }));
    await removal;
    assert.deepEqual(effects, ["요청 중"], `세션 변경 후 DELETE status=${status}`);
  }
});

test("#85-S26 응답을 잃으면 삭제를 재전송하지 않고 조회 결과로 접근 상태를 판단한다", async () => {
  const cases = [
    { managed: null, accessible: null, expected: ["목록 새로고침"] },
    { managed: "NOT_FOUND", accessible: null, expected: ["목록 확인 대기", "접근 무효화", "카드 빼기", "missing"] },
    { managed: "FORBIDDEN", accessible: null, expected: ["공통 조회", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "FORBIDDEN", expected: ["공통 조회", "목록 확인 대기", "접근 무효화", "카드 빼기", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "NOT_FOUND", expected: ["공통 조회", "목록 확인 대기", "접근 무효화", "카드 빼기", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "HTTP_ERROR", expected: ["공통 조회", "forbidden"] },
  ];

  for (const { managed, accessible, expected } of cases) {
    const input = `managed=${managed} accessible=${accessible}`;
    const { actions, effects, flow, pet } = removalFixture();
    actions.deletePet = async () => {
      effects.push("DELETE");
      throw new TypeError("연결 끊김");
    };
    actions.getManagedPet = async () => {
      effects.push("관리 상세 조회");
      if (managed) throw new ApplicationError(managed, "관리 상세 조회 실패");
    };
    actions.getAccessiblePet = async () => {
      effects.push("공통 조회");
      if (accessible) throw new ApplicationError(accessible, "공통 조회 실패");
    };

    await flow.remove(pet, actions);
    assert.deepEqual(effects.splice(0), ["요청 중", "DELETE", "unconfirmed", "요청 종료"], input);

    await flow.checkLatest(actions);
    assert.deepEqual(effects, ["요청 중", "관리 상세 조회", ...expected, "요청 종료"], input);
  }
});

// 제거 전 목록과 제거 뒤 목록을 차례로 돌려준다. 실패를 넣으면 그 차례에 오류를 낸다
function listSequence(...results: (string[] | Error)[]) {
  return async () => {
    const result = results.shift();
    if (!result) throw new Error("예상하지 못한 목록 조회");
    if (result instanceof Error) throw result;
    return result;
  };
}

test("#708-S1 #708-S2 #708-S3 마지막 반려동물이면 가족 유무로 삭제·승계 확인창을, 다른 아이가 있으면 기존 확인창을 연다", async () => {
  const cases = [
    { family: false, pets: ["42"], expected: "마지막 확인창 delete" },
    { family: true, pets: ["42"], expected: "마지막 확인창 transfer" },
    // 접근 가능 목록에는 소유한 아이와 가족으로 함께하는 아이가 함께 온다
    { family: true, pets: ["42", "7"], expected: "기존 확인창" },
    { family: false, pets: ["9", "42"], expected: "기존 확인창" },
  ];
  for (const { family, pets, expected } of cases) {
    const { actions, effects, flow, pet } = removalFixture();
    actions.hasFamily = async () => family;
    actions.listAccessiblePetIds = listSequence(pets, ["7"]);
    actions.confirm = () => { effects.push("기존 확인창"); return true; };
    await flow.remove(pet, actions);
    assert.deepEqual(effects.slice(0, 3), ["요청 중", expected, "DELETE"], `family=${family} pets=${pets}`);
  }

  const { actions, effects, flow, pet } = removalFixture();
  actions.listAccessiblePetIds = async () => ["42"];
  actions.confirmLast = async (kind) => { effects.push(`마지막 확인창 ${kind}`); return false; };
  await flow.remove(pet, actions);
  assert.deepEqual(effects, ["요청 중", "마지막 확인창 delete", "요청 종료"], "취소하면 제거 요청을 보내지 않는다");
});

test("#708-S4 목록을 읽지 못하거나 대상이 목록에 없으면 확인창 없이 목록 확인 실패를 안내한다", async () => {
  for (const list of [listSequence(new Error("연결 끊김")), async () => ["7"]]) {
    const { actions, effects, flow, pet } = removalFixture();
    let previewError = "";
    actions.listAccessiblePetIds = list;
    actions.setPreviewError = (message) => { previewError = message; };
    actions.confirm = () => { effects.push("기존 확인창"); return true; };
    await flow.remove(pet, actions);
    assert.deepEqual(effects, ["요청 중", "요청 종료"]);
    assert.match(previewError, /목록을 확인하지 못했어요/);
  }
});

test("#708-S6 제거 뒤 최신 목록이 0마리면 첫 시작 화면, 남아 있으면 관리 목록으로 완료 알림과 함께 이동한다", async () => {
  const cases = [
    { before: ["42"], after: [], expected: "첫 시작 화면으로 이동" },
    { before: ["42", "7"], after: ["7"], expected: "목록으로 이동" },
  ];
  for (const { before, after, expected } of cases) {
    const { actions, effects, flow, pet } = removalFixture();
    actions.listAccessiblePetIds = listSequence(before, after);
    actions.confirm = () => true;
    actions.confirmLast = async () => true;
    await flow.remove(pet, actions);
    assert.deepEqual(effects, ["요청 중", "DELETE", "목록 확인 대기", "접근 무효화", "카드 빼기", expected, "요청 종료"], `after=${after}`);
  }
});

test("#708-S7 제거 뒤 목록 확인에 실패해도 접근을 정리하고 카드를 뺀 채 목록만 다시 확인한다", async () => {
  const { actions, effects, flow, pet } = removalFixture();
  actions.listAccessiblePetIds = listSequence(["42"], new Error("연결 끊김"), new Error("연결 끊김"), []);

  await flow.remove(pet, actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "마지막 확인창 delete", "DELETE", "목록 확인 대기", "접근 무효화", "카드 빼기", "list-unconfirmed", "요청 종료"]);

  await flow.recheckList(actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "list-unconfirmed", "요청 종료"], "다시 실패하면 알림 없이 같은 상태");

  await flow.recheckList(actions);
  assert.deepEqual(effects, ["요청 중", "첫 시작 화면으로 이동", "요청 종료"], "제거 요청과 상세 조회 없이 이동");
});


test("#708-S7 기록 중인 아이를 제거해 접근을 잃거나, 목록 확인을 기다리는 동안 탭 복귀 재조회가 일어나도 관리 목록은 열린 채 목록 확인 결과를 보여 준다", () => {
  const idle = { status: "idle" } as const;
  for (const status of ["forbidden", "missing"] as const) {
    const lost = { status, pet: null, requestedId: "42" };
    assert.equal(emptyPetEntry("/pets", undefined, lost, idle, false, "42"), "open", `관리 목록 ${status}`);
    // 붙잡지 않으면 관리 목록도 확인 중으로 내려간다(#844 리뷰에서 찾은 멈춤)
    assert.equal(emptyPetEntry("/pets", undefined, lost, idle), "checking", `붙잡지 않음 ${status}`);
    // 같은 주소의 진입 재확인 중과 목록 확인 전 0마리여도 연 채 두고, 이동은 화면이 목록을 확인해 정한다 (고침 #836)
    assert.equal(emptyPetEntry("/pets", undefined, lost, idle, true, "42"), "open", `진입 재확인 중 ${status}`);
    assert.equal(emptyPetEntry("/pets", undefined, lost, { status: "done", remaining: 0 }, false, "42"), "open", `0마리 ${status}`);
  }
  // 탭 복귀 재조회는 계정 선택을 다시 읽어(확인 중) 실패하거나 0마리로 끝날 수 있다. 붙잡는 동안 관리 목록은 연 채 둔다
  const refocused = [
    [{ status: "loading", pet: null, requestedId: null }, "checking"],
    [{ status: "error", pet: null, requestedId: null }, "failed"],
    [{ status: "empty", pet: null, requestedId: null }, "welcome"],
  ] as const;
  for (const [state, before] of refocused) {
    assert.equal(emptyPetEntry("/pets", undefined, state, idle, false, "42"), "open", `목록 확인 대기 ${state.status}`);
    // 붙잡지 않았거나 관리 목록이 아닌 화면이면 기존 판단 그대로다. 경로는 정확히 /pets만 붙잡는다
    assert.equal(emptyPetEntry("/pets", undefined, state, idle), before, `대기 없음 ${state.status}`);
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, state, idle, false, "42"), before, `관리 상세 ${state.status}`);
    assert.equal(emptyPetEntry("/community", undefined, state, idle, false, "42"), before, `일반 화면 ${state.status}`);
  }
  assert.equal(emptyPetEntry("/pets", undefined, { status: "session-lost", pet: null, requestedId: null }, idle, false, "42"),
    "checking", "세션을 잃으면 로그인 복구에 맡긴다");
});

const serverPet = (id: string): ServerPet => ({ id, name: "친구", tag: "tag", species: "CAT", mode: "ACTIVE", accessRole: "OWNER", birthday: null, birthYear: null, ageByYear: null, profilePhoto: null });

// 계정 선택은 current를 기억하고, remaining에 없는 아이의 조회는 403이다. fail에 넣은 요청은 통신 실패다
function selectionFor(current: string, remaining: string[]) {
  const fail = { account: false, pet: false, list: false };
  // 값을 넣으면 그 뒤 시작한 계정 선택·남은 목록·아이 조회가 이 Promise가 끝날 때까지 멈춘다
  const pause: { account: Promise<void> | null; list: Promise<void> | null; pet: Promise<void> | null } = { account: null, list: null, pet: null };
  // 넣은 아이는 목록에는 나오지만 그 아이를 조회하는 순간 다른 기기에서 삭제돼 404가 된다
  const gone = new Set<string>();
  const values = new Map<string, string>();
  const hint = createPetSelectionHint(() => ({ getItem: (key) => values.get(key) ?? null, setItem: (key, value) => { values.set(key, value); }, removeItem: (key) => { values.delete(key); } }));
  const account: AccountSelectionSource = {
    get: async () => {
      const failing = fail.account;
      if (pause.account) await pause.account;
      if (failing) throw new ApplicationError("REQUEST_FAILED", "연결 끊김");
      return { petId: current, version: 0 };
    },
    put: async (petId, version) => ({ petId, version: version + 1 }),
    list: async () => {
      const failing = fail.list;
      if (pause.list) await pause.list;
      if (failing) throw new ApplicationError("REQUEST_FAILED", "연결 끊김");
      return remaining.map(serverPet);
    },
  };
  const selection = createServerPetSelection("a", async (id) => {
    if (pause.pet) await pause.pet;
    if (fail.pet) throw new ApplicationError("REQUEST_FAILED", "연결 끊김");
    if (gone.delete(id)) {
      remaining.splice(remaining.indexOf(id), 1);
      throw new ApplicationError("NOT_FOUND", "찾을 수 없어요");
    }
    if (!remaining.includes(id)) throw new ApplicationError("FORBIDDEN", "접근할 수 없어요");
    return serverPet(id);
  }, hint, () => undefined, () => true, Date.now, account);
  selection.activate();
  // 공급자(SelectedServerPetProvider)처럼 같은 주소(/pets)의 재확인과 탭 복귀 조회를 추적해 가장 늦은 확인을 기다린다
  const runs = createSelectionRuns();
  const source = { ...selection, reenter: () => runs.track(selection.enter("/pets|"), { entry: true }), settled: runs.settled };
  const recheck = (removedId: string) => recheckSelectionAfterRemoval(source, removedId, () => true);
  const focus = () => runs.track(selection.resolve());
  // 공급자가 화면에 넘기는 진입 확인 중 값과 같은 계산이다
  const entryPending = () => entryCheckPending(selection.getEntrySnapshot(), "/pets|", runs.isEntrySettled());
  return { selection, hint, fail, pause, gone, focus, recheck, entryPending, remove: (id: string) => remaining.splice(remaining.indexOf(id), 1) };
}

test("#870-S1 기록 중이 아닌 아이를 카드에서 제거하면 공통 선택을 다시 확인하지 않고 선택을 그대로 둔 채, 목록을 다시 읽을 때까지 기다린다", async () => {
  const { selection, hint, fail, recheck, remove } = selectionFor("7", ["7", "21"]);
  await selection.enter("/pets|");
  assert.equal(selection.getSnapshot().pet?.id, "7");

  const { actions, effects, flow } = removalFixture();
  const settled = Promise.withResolvers<void>();
  actions.listAccessiblePetIds = listSequence(["7", "21"], ["7"]);
  actions.deletePet = async () => { effects.push("DELETE"); remove("21"); };
  actions.denyAccess = () => { effects.push("접근 무효화"); selection.denyAccess("21"); };
  // 보리를 다시 조회하면 실패하는 상황이다. 다시 확인하지 않으므로 보리 선택이 사라지지 않는다 (#887 리뷰)
  fail.pet = true;
  actions.onRemoved = async (destination) => {
    effects.push(`${destination}에서 ${await recheck("21") === "kept" ? "목록만" : "재확인"}`);
    await settled.promise;
    effects.push("목록 다시 읽기");
  };
  const removal = flow.remove({ id: "21", name: "콩이" }, actions);
  await new Promise((done) => setImmediate(done));
  // 재확인이 끝나기 전에는 요청 중 표시가 남아 다른 카드의 삭제를 막는다
  assert.deepEqual(effects, ["요청 중", "DELETE", "목록 확인 대기", "접근 무효화", "카드 빼기", "/pets에서 목록만"]);
  settled.resolve();
  await removal;
  assert.deepEqual(effects.slice(-2), ["목록 다시 읽기", "요청 종료"]);
  assert.equal(selection.getSnapshot().status, "ready");
  assert.equal(selection.getSnapshot().pet?.id, "7", "보고 있던 아이 선택 유지");
  assert.equal(hint.read("a"), "7", "선택 힌트 유지");
});

test("#870-S2 기록 중인 아이를 카드에서 제거해도 /pets는 확인 중에서 멈추지 않고, 같은 주소의 진입 재확인으로 남은 아이를 다시 확인한다. 재확인이 실패하면 목록을 연 채 다시 시도한다", async () => {
  const { selection, fail, recheck, remove } = selectionFor("21", ["21", "7", "9"]);
  await selection.enter("/pets|");
  assert.equal(selection.getSnapshot().pet?.id, "21");
  const idle = { status: "idle" } as const;

  // 204 뒤: 목록을 붙잡고 접근을 무효화한다. 붙잡는 동안 관리 목록은 열려 있다
  remove("21");
  selection.denyAccess("21");
  assert.equal(selection.getSnapshot().status, "forbidden");
  assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), idle, false, "21"), "open");

  // 계정 선택 조회가 실패하면 재확인은 오류로 끝난다. 붙잡기를 풀지 않으므로 /pets는 열린 채 다시 시도할 수 있다 (#887 리뷰)
  fail.account = true;
  assert.equal(await recheck("21"), "failed", "제거한 아이를 가리키던 선택은 다시 확인하고, 조회 실패로 끝났다");
  assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), idle, false, "21"), "open", "실패해도 붙잡는 동안 연 채");
  assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), idle), "failed", "붙잡기를 풀면 일반 오류 화면이라 풀지 않는다");
  fail.account = false;

  // 같은 주소로 replace하는 대신 진입 확인을 다시 시작한다. 그 동안에도 붙잡기로 연 채 둔다
  const reentry = recheck("21");
  assert.equal(selection.getEntrySnapshot().pending, true);
  assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), idle, true, "21"), "open", "재확인 중");
  assert.equal(await reentry, "settled", "여러 마리라 고르지 않은 상태도 enter()는 false지만 실패가 아니다");
  // 계정 선택에 남은 제거한 아이는 403이라 남은 목록으로 이어지고, 여러 마리면 고르지 않은 상태로 끝난다
  assert.equal(selection.getEntrySnapshot().pending, false);
  assert.equal(selection.getSnapshot().status, "unselected");
  assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), idle, false), "open", "붙잡기를 푼 뒤");
});

test("#870-S1 다른 아이의 선택 조회가 진행 중일 때 제거가 끝나면 그 조회를 대체하지 않는다", async () => {
  const { selection, recheck, remove } = selectionFor("7", ["7", "21", "9"]);
  await selection.enter("/pets|");
  // 콩이(21) 삭제 응답을 기다리는 동안 보리(9)의 '이 아이와 기록하기'를 눌렀다 (#887 리뷰)
  const choosing = selection.confirm("9");
  assert.equal(selection.getSnapshot().status, "loading");
  remove("21");
  selection.denyAccess("21");
  assert.equal(await recheck("21"), "kept", "보리 조회 중이면 다시 확인하지 않는다");
  assert.equal(selection.getEntrySnapshot().pending, false, "진입 확인을 새로 시작하지 않음");
  assert.equal(await choosing, true);
  assert.equal(selection.getSnapshot().pet?.id, "9", "보리 선택이 반영된다");
});

test("#870-S2 탭 복귀 조회가 공통 선택 재확인을 대체하거나 먼저 시작돼도 최신 조회가 끝날 때까지 목록을 붙잡고, 그 결과로 판단한다", async () => {
  for (const latestFails of [false, true]) {
    const { selection, fail, pause, focus: returnToTab, recheck, remove } = selectionFor("21", ["21", "7", "9"]);
    await selection.enter("/pets|");
    remove("21");
    selection.denyAccess("21");

    const get = selection.getSnapshot;
    // 재확인의 계정 선택 조회가 끝나기 전에 탭 복귀로 새 확인을 시작한다. 먼저 시작한 확인은 대체된다 (#887 리뷰)
    let settled: string | undefined;
    const reentry = recheck("21").then((result) => { settled = result; });
    assert.equal(get().status, "loading");
    if (latestFails) fail.account = true;
    const latest = Promise.withResolvers<void>();
    pause.account = latest.promise;
    const focus = returnToTab();
    await new Promise((done) => setImmediate(done));
    // 먼저 시작한 재확인은 끝났지만 최신(탭 복귀) 조회가 남아 있다. 이때 붙잡기를 풀지 않는다
    assert.equal(get().status, "loading");
    assert.equal(settled, undefined, `최신 조회 전에는 끝나지 않음 latestFails=${latestFails}`);
    latest.resolve();
    await focus;
    await new Promise((done) => setImmediate(done));
    if (!latestFails) {
      assert.equal(settled, "settled", "최신 조회가 끝난 뒤에 확인을 마친다");
      assert.equal(get().status, "unselected");
    } else {
      assert.equal(settled, "failed", "최신 조회가 실패하면 목록 안에서 다시 확인할 수 있게 실패로 끝난다");
      assert.equal(emptyPetEntry("/pets", undefined, get(), { status: "idle" }, false, "21"), "open", "붙잡은 채 연다");
    }
    await reentry;
  }

  // 탭 복귀 조회가 먼저 시작된 경우. 계정 선택에 남은 제거한 아이를 조회해 403이면 unselected(그 아이)를 잠깐 내보낸 뒤
  // 남은 목록을 다시 읽는다. 진입 확인이 아니라 pending이 없으므로 중간 상태를 완료로 보지 않아야 한다 (#887 재리뷰)
  for (const latestFails of [false, true]) {
    const { selection, fail, pause, focus: returnToTab, recheck, remove } = selectionFor("21", ["21", "7", "9"]);
    await selection.enter("/pets|");
    remove("21");
    selection.denyAccess("21");

    const get = selection.getSnapshot;
    const seen: string[] = [];
    selection.subscribe(() => seen.push(`${get().status}:${get().requestedId}`));
    const list = Promise.withResolvers<void>();
    pause.list = list.promise;
    if (latestFails) fail.list = true;
    const focus = returnToTab();
    let settled: string | undefined;
    const waiting = recheck("21").then((result) => { settled = result; });
    await new Promise((done) => setImmediate(done));
    assert.ok(seen.includes("unselected:21"), "제거한 아이의 중간 상태를 거쳤다");
    assert.equal(selection.getEntrySnapshot().pending, false, "탭 복귀 조회는 진입 확인이 아니다");
    assert.equal(settled, undefined, `남은 목록 조회 전에는 끝나지 않음 latestFails=${latestFails}`);
    list.resolve();
    await focus;
    await new Promise((done) => setImmediate(done));
    if (!latestFails) {
      assert.equal(settled, "settled", "남은 목록 조회가 끝난 뒤에 확인을 마친다");
      assert.equal(get().status, "unselected");
      assert.equal(get().requestedId, null);
    } else {
      assert.equal(settled, "failed", "남은 목록 조회가 실패하면 목록 안에서 다시 확인할 수 있게 실패로 끝난다");
      assert.equal(emptyPetEntry("/pets", undefined, get(), { status: "idle" }, false, "21"), "open", "붙잡은 채 연다");
    }
    await waiting;
  }

  // 남은 아이가 한 마리라 자동으로 연결하던 보리(9)가 그 사이 다른 기기에서 삭제돼 404다. 자동 연결 실패는 뒤따르는 조회가 없는
  // unselected(보리)로 끝난다. 멈추지 않고 남은 목록을 다시 확인해 0마리면 empty로 끝나 첫 시작 화면으로 간다 (#887 재리뷰)
  for (const focusFirst of [false, true]) {
    const { selection, gone, focus: returnToTab, recheck, remove } = selectionFor("21", ["21", "9"]);
    await selection.enter("/pets|");
    remove("21");
    selection.denyAccess("21");
    gone.add("9");
    const seen: string[] = [];
    selection.subscribe(() => seen.push(`${selection.getSnapshot().status}:${selection.getSnapshot().requestedId}`));
    if (focusFirst) void returnToTab();
    assert.equal(await recheck("21"), "settled", `멈추지 않고 끝난다 focusFirst=${focusFirst}`);
    assert.ok(seen.includes("unselected:9"), "자동 연결 실패를 거쳤다");
    assert.equal(selection.getSnapshot().status, "empty", "남은 목록을 다시 확인해 0마리");
    assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }), "welcome", "붙잡기를 풀면 첫 시작 화면");
  }

  // 같은 주소 재확인의 첫 조회가 늦는 사이 탭 복귀 조회가 시작돼 먼저 끝난다. 이전 조회의 응답을 기다리지 않고
  // 최신 조회 결과로 마친다. 실패면 /pets를 연 채 목록에서 다시 시도한다 (#887 재리뷰)
  for (const latestFails of [false, true]) {
    const { selection, fail, pause, focus: returnToTab, recheck, entryPending, remove } = selectionFor("21", ["21", "7", "9"]);
    await selection.enter("/pets|");
    remove("21");
    selection.denyAccess("21");

    const slow = Promise.withResolvers<void>();
    pause.account = slow.promise;
    let settled: string | undefined;
    const waiting = recheck("21").then((result) => { settled = result; });
    pause.account = null;
    if (latestFails) fail.list = true;
    await returnToTab();
    await new Promise((done) => setImmediate(done));
    // 대체된 진입 확인은 이전 응답을 기다리느라 pending이지만, 최신 확인이 끝났으므로 화면에는 확인 중이 아니다 (#887 재리뷰)
    assert.equal(selection.getEntrySnapshot().pending, true, "이전 응답 대기");
    assert.equal(entryPending(), false, `최신 확인이 끝나면 진입 확인도 끝 latestFails=${latestFails}`);
    if (!latestFails) {
      assert.equal(settled, "settled", "이전 조회가 남아 있어도 최신 조회 결과로 마친다");
      assert.equal(selection.getSnapshot().status, "unselected");
      assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }, entryPending()), "open",
        "붙잡기를 풀어도 확인 중 화면으로 바뀌지 않는다");
    } else {
      assert.equal(settled, "failed", "최신 조회가 실패하면 이전 조회를 기다리지 않고 실패로 끝난다");
      assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }, false, "21"), "open", "붙잡은 채 연다");
    }
    slow.resolve();
    await waiting;
  }

  // 남은 아이가 한 마리다. 재확인의 첫 조회를 멈춰 둔 채 탭 복귀 조회가 먼저 끝나 그 아이를 연결해 /pets가 열린다.
  // 이전 응답을 계속 멈춰 둔 채 탭에 한 번 더 돌아와도, 이미 끝난 진입 확인을 다시 진행 중으로 되돌리지 않는다 (#887 재리뷰)
  {
    const { selection, pause, focus: returnToTab, recheck, entryPending, remove } = selectionFor("21", ["21", "9"]);
    await selection.enter("/pets|");
    remove("21");
    selection.denyAccess("21");

    const slow = Promise.withResolvers<void>();
    pause.account = slow.promise;
    const waiting = recheck("21");
    pause.account = null;
    await returnToTab();
    await new Promise((done) => setImmediate(done));
    assert.equal(selection.getSnapshot().pet?.id, "9", "남은 한 마리를 연결했다");
    assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }, entryPending()), "open");

    // 연결한 아이를 다시 조회하는 동안 멈춰 둔다
    const again = Promise.withResolvers<void>();
    pause.pet = again.promise;
    const secondFocus = returnToTab();
    await new Promise((done) => setImmediate(done));
    assert.equal(selection.getSnapshot().status, "loading", "두 번째 탭 복귀 조회가 진행 중");
    assert.equal(selection.getEntrySnapshot().pending, true, "이전 응답은 아직 대기");
    assert.equal(entryPending(), false, "두 번째 탭 복귀 조회 중에도 진입 확인은 끝난 상태");
    assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }, entryPending()), "open",
      "두 번째 탭 복귀 조회 중에도 확인 중 화면으로 바뀌지 않는다");
    again.resolve();
    await secondFocus;
    pause.pet = null;
    assert.equal(emptyPetEntry("/pets", undefined, selection.getSnapshot(), { status: "idle" }, entryPending()), "open");
    slow.resolve();
    await waiting;
  }
});

test("#85-S25 #85-S26 404·권한 상실 뒤 관리 목록 확인에 실패해도 제거 완료로 안내하지 않는다", () => {
  assert.equal(selectionUnconfirmed.status, "list-unconfirmed", "204 뒤에만 '목록 다시 확인'(완료 알림으로 이어짐)");
  assert.notEqual(lostListUnconfirmed.status, selectionUnconfirmed.status, "404 뒤에는 '관리 목록 확인'으로 이어 간다");
  assert.doesNotMatch(lostListUnconfirmed.message, /제거했어요/);
});
