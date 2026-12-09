import assert from "node:assert/strict";
import test from "node:test";
import { createFamilyApi } from "../features/family/api/familyApi.ts";
import { leaveFamilyPet, reloadAfterFamilyLeave } from "../features/family/utils/leaveFamilyPet.ts";
import type { ServerPet } from "../features/pet/types/ServerPet.ts";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint.ts";
import { createSelectionRuns } from "../features/pet/utils/selectionRuns.ts";
import { createServerPetSelection } from "../features/pet/utils/serverPetSelection.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

function serverPet(id: string): ServerPet {
  return {
    id, name: id, tag: "0001", species: "DOG", mode: "ACTIVE", accessRole: "FAMILY",
    birthday: null, birthYear: null, ageByYear: null, profilePhoto: null,
  };
}

function fixture(status: number) {
  const calls: string[] = [];
  const api = createFamilyApi(createApiClient({
    async fetch(url, init) {
      calls.push(`${init?.method} ${url}`);
      return new Response(status === 503 ? JSON.stringify({ message: "연결을 확인해 주세요." }) : null, { status });
    },
  }));
  const feedback = { dialogCloseRequested: false, expired: false, error: "" };
  const actions: Parameters<typeof leaveFamilyPet>[1] = {
    isCurrent: () => true,
    leave: () => api.leave("42"),
    closeDialog: () => { feedback.dialogCloseRequested = true; },
    expire: () => { feedback.expired = true; },
    showError: (error) => { feedback.error = error; },
    onAccessLost: async () => assert.fail("접근 상실로 처리하면 안 돼요."),
  };
  return { actions, calls, feedback };
}

test("#133-S11 탈퇴 성공과 403·404를 접근 상실로 처리하고 목록과 기록 대상을 재확인한다", async () => {
  for (const status of [204, 403, 404]) {
    const { actions, calls } = fixture(status);
    const remaining = [serverPet("7")];
    let accessible = [serverPet("42"), ...remaining];
    const account = {
      get: async () => ({ petId: "42", version: 1 }),
      put: async () => assert.fail("자동으로 복구한 선택을 서버에 쓰면 안 돼요."),
      list: async () => accessible,
    };
    const state = createServerPetSelection("5", async (id) => {
      const pet = accessible.find((item) => item.id === id);
      if (!pet) throw new ApplicationError("FORBIDDEN", "접근할 수 없어요.");
      return pet;
    }, createPetSelectionHint(() => ({ getItem: () => null, setItem: () => {}, removeItem: () => {} })),
    () => {}, () => true, Date.now, account);
    state.activate();
    await state.enter("/pets|");
    assert.equal(state.getSnapshot().pet?.id, "42");
    const runs = createSelectionRuns();
    const selection = { ...state, settled: runs.settled, reenter: () => runs.track(state.enter("/pets|")) };

    const list = async () => {
      calls.push("목록 조회");
      return accessible;
    };
    actions.onAccessLost = async (removed) => {
      assert.equal(removed, status === 204);
      accessible = remaining;
      selection.denyAccess("42");
      const result = await reloadAfterFamilyLeave(selection, "42", actions.isCurrent,
        status === 204 ? async () => { throw Error("목록 조회 실패"); } : list);
      if (status === 204) {
        assert.equal(result, null, "조회 오류는 목록 재확인 대상으로 남긴다");
        assert.deepEqual(await reloadAfterFamilyLeave(selection, "42", actions.isCurrent, list), remaining);
      } else {
        assert.deepEqual(result, remaining);
      }
    };

    await leaveFamilyPet(true, actions);
    assert.deepEqual(calls, ["DELETE /api/v1/families/members/me?petId=42", "목록 조회"]);
    assert.equal(selection.getSnapshot().pet?.id, "7");
  }
});

test("#133-S11 취소하면 탈퇴 요청이 없고, 실패 응답에 따라 오류 안내나 세션 만료로 처리한다", async () => {
  const cancelled = fixture(204);
  await leaveFamilyPet(false, cancelled.actions);
  assert.deepEqual(cancelled.calls, []);
  assert.equal(cancelled.feedback.dialogCloseRequested, true);

  const failure = fixture(503);
  await leaveFamilyPet(true, failure.actions);
  assert.equal(failure.feedback.error, "연결을 확인해 주세요.");
  assert.equal(failure.feedback.dialogCloseRequested, false);

  const expired = fixture(401);
  await leaveFamilyPet(true, expired.actions);
  assert.equal(expired.feedback.expired, true);
});
