import assert from "node:assert/strict";
import test from "node:test";

import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import { createPetRemovalFlow } from "../features/pet/utils/petManagementRemoval.ts";
import { emptyPetEntry } from "../features/pet/utils/emptyPetEntry.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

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
    holdDetail: () => { effects.push("목록 확인 대기"); },
    closeDetail: () => { effects.push("상세 닫기"); },
    onRemoved: (destination) => { effects.push(destination === "/pets" ? "목록으로 이동" : "첫 시작 화면으로 이동"); },
    onReload: () => { effects.push("상세 새로고침"); },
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
  assert.deepEqual(effects, ["요청 중", "DELETE", "목록 확인 대기", "접근 무효화", "상세 닫기", "목록으로 이동", "요청 종료"]);
});

test("#85-S25 권한 오류는 실패로 표시하고, 대상 없음(404)이면 이전 상세를 닫으며, 바뀐 세션에 이전 응답을 적용하지 않는다", async () => {
  const failures = [[401, "login-required"], [403, "forbidden"], [404, "missing"]] as const;
  for (const [status, failure] of failures) {
    const { actions, effects, flow, pet } = removalFixture();
    const api = createPetManagementApi(createApiClient({
      fetch: async () => Response.json({ message: "요청을 완료하지 못했어요." }, { status }),
    }));
    actions.deletePet = () => api.remove("42");
    await flow.remove(pet, actions);
    assert.deepEqual(effects, status === 404
      ? ["요청 중", "접근 무효화", "상세 닫기", failure, "요청 종료"]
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
    { managed: null, accessible: null, expected: ["상세 새로고침"] },
    { managed: "NOT_FOUND", accessible: null, expected: ["접근 무효화", "상세 닫기", "missing"] },
    { managed: "FORBIDDEN", accessible: null, expected: ["공통 조회", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "FORBIDDEN", expected: ["공통 조회", "접근 무효화", "상세 닫기", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "NOT_FOUND", expected: ["공통 조회", "접근 무효화", "상세 닫기", "forbidden"] },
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
    assert.deepEqual(effects, ["요청 중", "DELETE", "목록 확인 대기", "접근 무효화", "상세 닫기", expected, "요청 종료"], `after=${after}`);
  }
});

test("#708-S7 제거 뒤 목록 확인에 실패해도 접근을 정리하고 상세를 닫은 채 목록만 다시 확인한다", async () => {
  const { actions, effects, flow, pet } = removalFixture();
  actions.listAccessiblePetIds = listSequence(["42"], new Error("연결 끊김"), new Error("연결 끊김"), []);

  await flow.remove(pet, actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "마지막 확인창 delete", "DELETE", "목록 확인 대기", "접근 무효화", "상세 닫기", "list-unconfirmed", "요청 종료"]);

  await flow.recheckList(actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "list-unconfirmed", "요청 종료"], "다시 실패하면 알림 없이 같은 상태");

  await flow.recheckList(actions);
  assert.deepEqual(effects, ["요청 중", "첫 시작 화면으로 이동", "요청 종료"], "제거 요청과 상세 조회 없이 이동");
});

test("#708-S7 보고 있던 아이를 제거해 접근을 잃거나, 목록 확인을 기다리는 동안 탭 복귀 재조회가 일어나도 관리 상세는 열린 채 목록 확인 결과를 보여 준다", () => {
  const idle = { status: "idle" } as const;
  for (const status of ["forbidden", "missing"] as const) {
    const lost = { status, pet: null, requestedId: "42" };
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, lost, idle), "open", `관리 상세 ${status}`);
    // 다른 일반 화면과 남은 아이 0마리 확인 결과는 기존 판단을 그대로 따른다
    assert.equal(emptyPetEntry("/community", undefined, lost, idle), "checking", `일반 화면 ${status}`);
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, lost, { status: "done", remaining: 0 }), "welcome", `0마리 ${status}`);
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, lost, idle, true), "checking", `주소 진입 확인 중 ${status}`);
  }
  // 탭 복귀 재조회는 계정 선택을 다시 읽어(확인 중) 실패하거나 0마리로 끝날 수 있다. 제거한 아이의 관리 상세는 그 동안 열어 둔다 (#814 재리뷰)
  const refocused = [
    [{ status: "loading", pet: null, requestedId: null }, "checking"],
    [{ status: "error", pet: null, requestedId: null }, "failed"],
    [{ status: "empty", pet: null, requestedId: null }, "welcome"],
  ] as const;
  for (const [state, before] of refocused) {
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, state, idle, false, "42"), "open", `목록 확인 대기 ${state.status}`);
    // 붙잡지 않았거나, 다른 아이의 관리 상세·다른 화면이면 기존 판단 그대로다
    assert.equal(emptyPetEntry("/pets/manage/42", undefined, state, idle), before, `대기 없음 ${state.status}`);
    assert.equal(emptyPetEntry("/pets/manage/7", undefined, state, idle, false, "42"), before, `다른 아이 ${state.status}`);
    assert.equal(emptyPetEntry("/community", undefined, state, idle, false, "42"), before, `일반 화면 ${state.status}`);
  }
  assert.equal(emptyPetEntry("/pets/manage/42", undefined, { status: "session-lost", pet: null, requestedId: null }, idle, false, "42"),
    "checking", "세션을 잃으면 로그인 복구에 맡긴다");
});
