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
  const view = { dialogOpen: true, cards: [serverPet("42"), serverPet("7")], expired: false, error: "" };
  const actions: Parameters<typeof leaveFamilyPet>[1] = {
    isCurrent: () => true,
    leave: () => api.leave("42"),
    closeDialog: () => { view.dialogOpen = false; },
    expire: () => { view.expired = true; },
    showError: (error) => { view.error = error; },
    onAccessLost: async () => assert.fail("카드를 빼면 안 돼요."),
  };
  return { actions, calls, view };
}

test("#133-S11 탈퇴 성공과 403·404에서 카드를 빼고 남은 목록과 기록 대상을 확인한다", async () => {
  for (const status of [204, 403, 404]) {
    const { actions, calls, view } = fixture(status);
    const remaining = [serverPet("7")];
    let accessible = view.cards;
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
      view.dialogOpen = false;
      view.cards = remaining;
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
    assert.equal(view.dialogOpen, false);
    assert.deepEqual(view.cards.map((pet) => pet.id), ["7"]);
    assert.equal(selection.getSnapshot().pet?.id, "7");
  }
});

test("#133-S11 취소하면 요청이 없고, 실패하면 카드를 유지한 채 오류를 안내한다", async () => {
  const cancelled = fixture(204);
  await leaveFamilyPet(false, cancelled.actions);
  assert.deepEqual(cancelled.calls, []);
  assert.equal(cancelled.view.dialogOpen, false);
  assert.equal(cancelled.view.cards.length, 2);

  const failure = fixture(503);
  await leaveFamilyPet(true, failure.actions);
  assert.equal(failure.view.error, "연결을 확인해 주세요.");
  assert.equal(failure.view.dialogOpen, true);
  assert.equal(failure.view.cards.length, 2);

  const expired = fixture(401);
  await leaveFamilyPet(true, expired.actions);
  assert.equal(expired.view.expired, true);
  assert.equal(expired.view.cards.length, 2);
});
