import assert from "node:assert/strict";
import test from "node:test";

import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import type { ManagedPet, RegisterPetInput } from "../features/pet/types/ManagedPet.ts";
import { birthSelectionError } from "../features/pet/utils/birthDateSelection.ts";
import { profileChanges, profileInput, rebaseProfileInput } from "../features/pet/utils/petManagementEdit.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

const input: RegisterPetInput = { name: "보리", species: "DOG", birthday: "" };
const pet: ManagedPet = {
  ...input, id: "15", tag: "b0ri", mode: "ACTIVE", profilePhotoUrl: null,
  birthday: null, birthYear: null, birthMonth: null, birthPrecision: null, ageByYear: null,
};

test("#315-S1 등록은 선택한 범위에 맞는 출생 필드만 보낸다", async () => {
  const requests: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(url, options) {
      assert.equal(url, "/api/v1/pets");
      assert.equal(options?.method, "POST");
      requests.push(JSON.parse(String(options?.body)));
      return Response.json({ ...pet, petId: 15, profilePhoto: null });
    },
  }));

  for (const birthday of ["", "2021", "2021-04", "2021-04-12"]) {
    await api.register({ ...input, birthday }, 14);
  }
  const profile = { name: "보리", species: "DOG", profilePhotoAssetId: 14 };
  assert.deepEqual(requests, [
    profile,
    { ...profile, birthYear: 2021 },
    { ...profile, birthYear: 2021, birthMonth: 4 },
    { ...profile, birthday: "2021-04-12" },
  ]);
});

test("#315-S2 저장 정밀도를 선택기에 복원하고 이름만 수정하는 PATCH는 출생 정보를 생략한다", async () => {
  const requests: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(url, options) {
      assert.equal(url, "/api/v1/pets/15");
      assert.equal(options?.method, "PATCH");
      requests.push(JSON.parse(String(options?.body)));
      return new Response(null, { status: 204 });
    },
  }));
  const cases: [Partial<ManagedPet>, string][] = [
    [{ birthday: "2021-04-12", birthYear: 2021, birthMonth: 4, birthPrecision: "DAY" }, "2021-04-12"],
    [{ birthYear: 2021, birthMonth: 4, birthPrecision: "MONTH" }, "2021-04"],
    [{ birthYear: 2021, birthPrecision: "YEAR" }, "2021"],
    [{}, ""],
    [{ birthday: "1899-12-31" }, "1899-12-31"],
    [{ birthYear: 2021 }, "2021"],
  ];
  for (const [response, birthday] of cases) {
    const original = profileInput({ ...pet, ...response });
    assert.equal(original.birthday, birthday);
    await api.edit(pet.id, profileChanges(original, { ...original, name: "바꾼 이름" }));
  }
  assert.deepEqual(requests, cases.map(() => ({ name: "바꾼 이름" })));
});

test("#315-S3 같은 해의 정밀도 변경만 명시하고 충돌 후 저장값과 비교한다", async () => {
  const requests: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(_url, options) {
      requests.push(JSON.parse(String(options?.body)));
      return new Response(null, { status: 204 });
    },
  }));
  const exact = { ...input, birthday: "2021-04-12" };
  const month = { ...input, birthday: "2021-04" };
  const year = { ...input, birthday: "2021" };
  assert.deepEqual(profileChanges(exact, exact), {});
  assert.equal(rebaseProfileInput(exact, { ...exact, name: "변경" }, month).birthday, "2021-04");
  assert.deepEqual(profileChanges(month, rebaseProfileInput(exact, month, month)), {});

  await api.edit(pet.id, profileChanges(month, rebaseProfileInput(exact, year, month)));
  await api.edit(pet.id, profileChanges(exact, month));
  await api.edit(pet.id, profileChanges(year, exact));
  await api.edit(pet.id, profileChanges(exact, { ...year, birthday: "2020" }));
  assert.deepEqual(requests, [
    { birthYear: 2021, birthPrecision: "YEAR" },
    { birthYear: 2021, birthMonth: 4, birthPrecision: "MONTH" },
    { birthday: "2021-04-12" },
    { birthYear: 2020, birthPrecision: "YEAR" },
  ]);
});

test("#315-S4 잘못된 값과 미래의 연·월·일은 저장 요청 전에 거절한다", async () => {
  const today = "2026-11-30";
  for (const value of ["", "1900", "2026", "2026-11", "1899-12-31", "2024-02-29"]) {
    assert.equal(birthSelectionError(value, today), undefined, value);
  }
  for (const value of ["1899", "2027", "2026-12", "2026-12-01", "2021-00", "2021-13", "2021-4", "2023-02-29"]) {
    assert.ok(birthSelectionError(value, today), value);
  }

  let requests = 0;
  const api = createPetManagementApi(createApiClient({
    async fetch() { requests++; return new Response(null, { status: 204 }); },
  }));
  for (const birthday of ["1899", "2021-13", "2023-02-29", "9999-01"]) {
    await assert.rejects(api.register({ ...input, birthday }, 14), { code: "VALIDATION" });
    await assert.rejects(api.edit(pet.id, { birthday }), { code: "VALIDATION" });
  }
  assert.equal(requests, 0);
});
