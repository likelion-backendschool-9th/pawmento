import assert from "node:assert/strict";
import test from "node:test";

import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import { createPetRemovalFlow } from "../features/pet/utils/petManagementRemoval.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

type Actions = Parameters<ReturnType<typeof createPetRemovalFlow>["checkLatest"]>[0];

function removalFixture() {
  const effects: string[] = [];
  const actions: Actions = {
    isCurrent: () => true,
    hasFamily: async () => false,
    confirm: () => true,
    deletePet: async () => { effects.push("DELETE"); },
    getManagedPet: async () => { effects.push("관리 상세 조회"); },
    getAccessiblePet: async () => { effects.push("공통 조회"); },
    denyAccess: () => { effects.push("접근 무효화"); },
    onRemoved: () => { effects.push("목록으로 이동"); },
    onReload: () => { effects.push("상세 새로고침"); },
    setBusy: (busy) => { effects.push(busy ? "요청 중" : "요청 종료"); },
    setPreviewError: () => {},
    setFailure: (error) => { if (error) effects.push(error.status); },
  };
  return { actions, effects, flow: createPetRemovalFlow() };
}

test("#85-S23 확인을 취소하면 삭제하지 않고 확정한 요청은 한 번만 전송한다", async () => {
  const { actions, effects, flow } = removalFixture();
  let confirmed = false;
  let confirmations = 0;
  actions.confirm = (message) => {
    assert.match(message, /콩이/);
    assert.match(message, /함께하는 가족이 없어요/);
    confirmations++;
    return confirmed;
  };

  await flow.remove("콩이", actions);
  assert.deepEqual(effects.splice(0), ["요청 중", "요청 종료"]);

  const started = Promise.withResolvers<void>();
  const response = Promise.withResolvers<void>();
  actions.deletePet = async () => {
    effects.push("DELETE");
    started.resolve();
    return response.promise;
  };
  confirmed = true;
  const removal = flow.remove("콩이", actions);
  await started.promise;
  await flow.remove("콩이", actions);
  await flow.checkLatest(actions);

  assert.equal(confirmations, 2);
  assert.deepEqual(effects, ["요청 중", "DELETE"]);

  response.resolve();
  await removal;
  assert.deepEqual(effects, ["요청 중", "DELETE", "접근 무효화", "목록으로 이동", "요청 종료"]);
});

test("#85-S25 권한 오류는 실패로 표시하고 바뀐 세션에 이전 응답을 적용하지 않는다", async () => {
  const failures = [[401, "login-required"], [403, "forbidden"], [404, "missing"]] as const;
  for (const [status, failure] of failures) {
    const { actions, effects, flow } = removalFixture();
    const api = createPetManagementApi(createApiClient({
      fetch: async () => Response.json({ message: "요청을 완료하지 못했어요." }, { status }),
    }));
    actions.deletePet = () => api.remove("42");
    await flow.remove("콩이", actions);
    assert.deepEqual(effects, status === 404
      ? ["요청 중", "접근 무효화", failure, "요청 종료"]
      : ["요청 중", failure, "요청 종료"], `DELETE status=${status}`);
  }

  for (const status of [204, 404]) {
    const { actions, effects, flow } = removalFixture();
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
    const removal = flow.remove("콩이", actions);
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
    { managed: "NOT_FOUND", accessible: null, expected: ["접근 무효화", "missing"] },
    { managed: "FORBIDDEN", accessible: null, expected: ["공통 조회", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "FORBIDDEN", expected: ["공통 조회", "접근 무효화", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "NOT_FOUND", expected: ["공통 조회", "접근 무효화", "forbidden"] },
    { managed: "FORBIDDEN", accessible: "HTTP_ERROR", expected: ["공통 조회", "forbidden"] },
  ];

  for (const { managed, accessible, expected } of cases) {
    const input = `managed=${managed} accessible=${accessible}`;
    const { actions, effects, flow } = removalFixture();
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

    await flow.remove("콩이", actions);
    assert.deepEqual(effects.splice(0), ["요청 중", "DELETE", "unconfirmed", "요청 종료"], input);

    await flow.checkLatest(actions);
    assert.deepEqual(effects, ["요청 중", "관리 상세 조회", ...expected, "요청 종료"], input);
  }
});
