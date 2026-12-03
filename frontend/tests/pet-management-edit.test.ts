import assert from "node:assert/strict";
import test from "node:test";
import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import { applyProfileChanges, profileChanges, rebaseProfileInput } from "../features/pet/utils/petManagementEdit.ts";
import type { RegisterPetInput } from "../features/pet/types/ManagedPet.ts";
import { createApiClient, type ApiClient } from "../lib/http/apiClient.ts";

const original: RegisterPetInput = {
  name: "콩이",
  species: "DOG",
  breed: "푸들",
  birthday: "2015-03-02",
};

test("#85-S7 수정한 필드만 PATCH하고 품종 삭제는 빈 문자열을 전송한다", async () => {
  const requests: unknown[] = [];
  const http = {
    patch: async <T>(path: string, body: unknown): Promise<T> => {
      requests.push({ path, body });
      return undefined as T;
    },
  } as ApiClient;
  const api = createPetManagementApi(http);
  const changes = profileChanges(original, { ...original, name: " 콩콩 ", breed: "" });
  await api.edit("15", changes);
  assert.deepEqual(requests, [{ path: "/pets/15", body: { name: "콩콩", breed: "" } }]);
});

test("#85-S7 출생 정보를 바꾸지 않거나 비워도 저장값을 지우지 않는다 (고침 #315: 빈 선택은 생략)", () => {
  assert.deepEqual(profileChanges(original, original), {});
  assert.deepEqual(profileChanges(original, { ...original, birthday: "" }), {});
});

test("#85-S8 수정 API는 HTTP 실패를 화면이 해석할 수 있는 앱 오류로 변환한다", async () => {
  for (const [status, code] of [
    [401, "UNAUTHORIZED"],
    [403, "FORBIDDEN"],
    [404, "NOT_FOUND"],
    [409, "CONFLICT"],
  ] as const) {
    const http = createApiClient({
      fetch: async () => Response.json({ code: "SERVER_CODE", message: "실패" }, { status }),
    });
    await assert.rejects(createPetManagementApi(http).edit("15", { name: "콩콩" }), {
      name: "ApplicationError",
      code,
      message: "실패",
    });
  }
});

test("#85-S8 최신 프로필과 병합해도 미저장 편집을 유지하고 변경한 필드만 다시 보내며, 앞뒤 공백만 바꾼 입력은 서버 값을 덮지 않는다", () => {
  const input = { ...original, name: " 콩콩 ", breed: "" };
  const latest: RegisterPetInput = {
    name: "서버 이름",
    species: "CAT",
    breed: "서버 품종",
    birthday: "2016-04-05",
  };

  const merged = rebaseProfileInput(original, input, latest);
  assert.deepEqual(merged, { ...latest, name: " 콩콩 ", breed: "" });
  assert.deepEqual(profileChanges(latest, merged), { name: "콩콩", breed: "" });

  // 앞뒤 공백만 바꾼 입력은 서버의 최신 이름이나 품종을 덮지 않는다
  const latestNames = { ...original, name: "서버 이름", breed: "서버 품종" };
  const spaced = { ...original, name: " 콩이 ", breed: " 푸들 " };
  assert.deepEqual(rebaseProfileInput(original, spaced, latestNames), latestNames);
});


test("#516-S1 직접 입력 이름을 바꿀 때는 새 이름과 코드를 함께 보내고 기본 종류로 바꾸면 코드만 보낸다", async () => {
  const requests: unknown[] = [];
  const http = {
    patch: async <T>(_path: string, body: unknown): Promise<T> => {
      requests.push(body);
      return undefined as T;
    },
  } as ApiClient;
  const api = createPetManagementApi(http);
  const custom: RegisterPetInput = { ...original, species: "CUSTOM", customSpeciesName: "저빌" };
  await api.edit("15", profileChanges(custom, { ...custom, customSpeciesName: "수달" }));
  const toBird = profileChanges(custom, { ...custom, species: "BIRD", customSpeciesName: undefined });
  assert.deepEqual(applyProfileChanges(custom, toBird), { ...original, species: "BIRD" });
  assert.deepEqual(applyProfileChanges(custom, { name: "콩콩" }), { ...custom, name: "콩콩" });
  await api.edit("15", toBird);
  const legacy: RegisterPetInput = { ...original, species: "OTHER" };
  await api.edit("15", profileChanges(legacy, { ...legacy, name: "콩콩" }));
  assert.deepEqual(requests, [
    { species: "CUSTOM", customSpeciesName: "수달" },
    { species: "BIRD" },
    { name: "콩콩" },
  ]);
});
