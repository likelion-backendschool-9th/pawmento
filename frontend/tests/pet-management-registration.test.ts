import assert from "node:assert/strict";
import test from "node:test";

import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import type { ManagedPet, RegisterPetInput } from "../features/pet/types/ManagedPet.ts";
import {
  createPetRegistrationSubmission,
  registerPetWithPreparedPhoto,
  registrationFlow,
  type RegistrationState,
} from "../features/pet/utils/petRegistrationSubmission.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

const input: RegisterPetInput = { name: " 보리 ", species: "DOG", birthday: "" };

test("#85-S4 등록은 서버에 한 번 요청하고 응답의 ID·태그·모드를 사용한다", async () => {
  let calls = 0;
  const http = createApiClient({
    async fetch(url, options) {
      calls += 1;
      assert.equal(url, "/api/v1/pets");
      assert.equal(options?.method, "POST");
      assert.equal(options?.credentials, "include");
      assert.deepEqual(JSON.parse(String(options?.body)), { name: "보리", species: "DOG", profilePhotoAssetId: 14 });
      return Response.json({
        petId: 85, name: "보리", tag: "b0ri", species: "DOG",
        birthday: null, birthYear: null, birthMonth: null, birthPrecision: null, ageByYear: null, mode: "ACTIVE", profilePhoto: null,
      }, { status: 201 });
    },
  });

  const registered = await createPetManagementApi(http).register(input, 14);
  assert.deepEqual([registered.id, registered.tag, registered.mode], ["85", "b0ri", "ACTIVE"]);
  assert.equal(calls, 1);
});

test("#85-S14 등록에는 동물 종류가 필요하고 직접 입력은 확정된 이름만 전송한다", async () => {
  let calls = 0;
  const api = createPetManagementApi(createApiClient({ fetch: async () => {
    calls += 1;
    return new Response(null, { status: 500 });
  } }));
  for (const invalid of [
    { ...input, species: undefined },
    { ...input, species: "CUSTOM", customSpeciesName: " 저빌 " },
  ]) {
    await assert.rejects(api.register(invalid as RegisterPetInput, 14), { code: "VALIDATION" });
  }
  assert.equal(calls, 0);
});

test("#85-S5 빈 이름·21자 이름·미래 생일은 요청을 보내기 전에 거절한다", async () => {
  let calls = 0;
  const http = createApiClient({
    async fetch() {
      calls += 1;
      return new Response(null, { status: 500 });
    },
  });
  const api = createPetManagementApi(http);

  for (const invalid of [{ name: " " }, { name: "보".repeat(21) }, { birthday: "2999-01-01" }]) {
    await assert.rejects(api.register({ ...input, ...invalid }, 14), { code: "VALIDATION" });
  }
  assert.equal(calls, 0);
});

test("#85-S5 서버 검증 오류를 안내에 사용할 수 있게 전달한다", async () => {
  const http = createApiClient({
    fetch: async () => Response.json({ code: "VALIDATION", message: "서버 입력 오류" }, { status: 400 }),
  });
  await assert.rejects(createPetManagementApi(http).register(input, 14), {
    code: "VALIDATION", message: "서버 입력 오류",
  });
});

test("#85-S5 응답을 못 받은 등록은 다시 전송하지 않는다", async () => {
  let calls = 0;
  const http = createApiClient({
    async fetch() {
      calls += 1;
      throw new TypeError("network unavailable");
    },
  });

  await assert.rejects(createPetManagementApi(http).register(input, 14), { code: "PET_REGISTRATION_UNCONFIRMED" });
  assert.equal(calls, 1);
});

const pet: ManagedPet = {
  id: "85", name: "보리", tag: "b0ri", species: "DOG",
  birthday: null, birthYear: null, birthMonth: null, birthPrecision: null, ageByYear: null, mode: "ACTIVE", profilePhotoUrl: null,
};

test("#85-S5 진행 중 두 번째 제출을 무시하고 성공 처리를 한 번만 한다", async () => {
  let calls = 0;
  const response = Promise.withResolvers<ManagedPet>();
  const form = registrationForm(async () => {
    calls += 1;
    return response.promise;
  });

  const pending = form.submit();
  await form.submit();
  assert.equal(calls, 1);
  assert.deepEqual(form.states, [{ status: "saving" }]);
  assert.deepEqual(form.saved, []);

  response.resolve(pet);
  await pending;
  assert.deepEqual(form.states, [{ status: "saving" }, { status: "saved" }]);
  assert.deepEqual(form.saved, [pet]);
});

test("#85-S5 400이면 오류를 표시하고 같은 입력으로 다시 제출할 수 있다", async () => {
  const requested: unknown[] = [];
  const http = createApiClient({
    async fetch(_url, options) {
      requested.push(JSON.parse(String(options?.body)));
      return Response.json({ code: "VALIDATION", message: "서버 입력 오류" }, { status: 400 });
    },
  });
  const form = registrationForm((values) => createPetManagementApi(http).register(values, 14));

  await form.submit();
  assert.deepEqual(form.states, [{ status: "saving" }, { status: "idle", message: "서버 입력 오류" }]);
  assert.deepEqual(form.saved, []);
  await form.submit();
  assert.deepEqual(requested, [
    { name: "보리", species: "DOG", profilePhotoAssetId: 14 },
    { name: "보리", species: "DOG", profilePhotoAssetId: 14 },
  ]);
  assert.deepEqual(form.saved, []);
});

test("#85-S5 등록 결과가 불명확하면 같은 사진으로 다시 시도하라고 안내한다", async () => {
  let calls = 0;
  const http = createApiClient({
    async fetch() {
      calls += 1;
      throw new TypeError("network unavailable");
    },
  });
  const form = registrationForm((values) => createPetManagementApi(http).register(values, 14));

  await form.submit();
  assert.equal(calls, 1);
  assert.deepEqual(form.states, [
    { status: "saving" },
    { status: "unconfirmed", message: "등록 결과를 확인하지 못했어요. 같은 사진으로 다시 시도해 주세요." },
  ]);
  assert.deepEqual(form.saved, []);
});

test("#85-S3 활성 출처가 demo면 서버 등록을 시작하지 않는다", async () => {
  let calls = 0;
  const form = registrationForm(async () => {
    calls += 1;
    return pet;
  });
  form.changeSession({ source: "demo", accountId: "A" });

  await form.submit();
  assert.equal(calls, 0);
  assert.deepEqual(form.states, []);
  assert.deepEqual(form.saved, []);
});

test("#85-S3 출처·계정 전환 또는 화면 이탈 후 늦은 등록 결과를 폐기한다", async () => {
  for (const session of [
    { source: "demo", accountId: "A" },
    { source: "http", accountId: "B" },
    null,
  ] as const) {
    const response = Promise.withResolvers<ManagedPet>();
    const form = registrationForm(() => response.promise);
    const pending = form.submit();
    form.changeSession(session);
    response.resolve(pet);
    await pending;
    assert.deepEqual(form.states, [{ status: "saving" }]);
    assert.deepEqual(form.saved, []);
  }
});

test("#85-S3 같은 HTTP 세션의 401은 로그인 안내를 표시한다", async () => {
  const http = createApiClient({
    fetch: async () => Response.json({ code: "UNAUTHORIZED", message: "로그인이 필요해요." }, { status: 401 }),
  });
  const form = registrationForm((values) => createPetManagementApi(http).register(values, 14));

  await form.submit();
  assert.deepEqual(form.states, [
    { status: "saving" },
    { status: "login-required", message: "로그인이 필요해요." },
  ]);
  assert.deepEqual(form.saved, []);
});

test("#627-S3 등록 응답을 놓치면 같은 사진 자산 ID로 재시도해 서버 프로필을 복구한다", async () => {
  const bodies: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(_url, options) {
      bodies.push(JSON.parse(String(options?.body)));
      if (bodies.length === 1) throw new TypeError("network timeout");
      return Response.json({ petId: 85, name: "보리", tag: "b0ri", species: "DOG", mode: "ACTIVE" });
    },
  }));
  const submit = createPetRegistrationSubmission(
    () => ({ source: "http", accountId: "A" }),
  );
  const statuses: string[] = [];
  const saved: string[] = [];
  let uploads = 0;
  const cache = { current: undefined as number | undefined };
  const retry = () => submit(input, (values) => registerPetWithPreparedPhoto(
    cache,
    async () => { uploads++; return 14; },
    (assetId) => api.register(values, assetId),
  ), ({ status }) => statuses.push(status), (pet) => saved.push(pet.id));

  await retry();
  await retry();
  assert.deepEqual(statuses, ["saving", "unconfirmed", "saving", "saved"]);
  assert.equal(uploads, 1);
  assert.deepEqual(bodies, [
    { name: "보리", species: "DOG", profilePhotoAssetId: 14 },
    { name: "보리", species: "DOG", profilePhotoAssetId: 14 },
  ]);
  assert.deepEqual(saved, ["85"]);
});

test("#627-S6 사진 자산이 404·409로 거절되면 다음 제출에서 같은 파일을 새로 업로드한다", async () => {
  for (const status of [404, 409]) {
    const assetIds: number[] = [];
    const api = createPetManagementApi(createApiClient({
      async fetch(_url, options) {
        assetIds.push(JSON.parse(String(options?.body)).profilePhotoAssetId);
        if (assetIds.length === 1) {
          return Response.json({ message: "이 사진을 등록에 사용할 수 없어요." }, { status });
        }
        return Response.json({ petId: 85, name: "보리", tag: "b0ri", species: "DOG", mode: "ACTIVE" });
      },
    }));
    const cache = { current: 14 as number | undefined };
    let uploads = 0;
    const form = registrationForm((values) => registerPetWithPreparedPhoto(
      cache,
      async () => { uploads++; return 15; },
      (assetId) => api.register(values, assetId),
    ));

    await form.submit();
    assert.equal(cache.current, undefined, `status=${status}`);
    assert.deepEqual(form.states.at(-1), {
      status: "idle", message: "이 사진을 등록에 사용할 수 없어요.",
    }, `status=${status}`);
    await form.submit();
    assert.deepEqual(assetIds, [14, 15], `status=${status}`);
    assert.equal(uploads, 1, `status=${status}`);
    assert.equal(form.saved[0]?.id, "85", `status=${status}`);
  }
});

function registrationForm(register: (input: RegisterPetInput) => Promise<ManagedPet>) {
  type Session = ReturnType<Parameters<typeof createPetRegistrationSubmission>[0]>;
  let session: Session = { source: "http", accountId: "A" };
  const submit = createPetRegistrationSubmission(() => session);
  const states: RegistrationState[] = [];
  const saved: ManagedPet[] = [];
  return {
    states,
    saved,
    changeSession(next: Session) { session = next; },
    submit: () => submit(input, register, (state) => states.push(state), (result) => saved.push(result)),
  };
}

test("#888-S4 첫 등록은 고른 시작 공간을 등록 본문에 담고, 고르지 않은 등록은 mode를 보내지 않는다", async () => {
  const bodies: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(_url, options) {
      const body = JSON.parse(String(options?.body));
      bodies.push(body);
      return Response.json({ petId: 85, name: "보리", tag: "b0ri", species: "DOG", mode: body.mode ?? "ACTIVE" }, { status: 201 });
    },
  }));

  const garden = await api.register(input, 14, "GARDEN");
  await api.register(input, 15);
  assert.equal(garden.mode, "GARDEN");
  assert.deepEqual(bodies, [
    { name: "보리", species: "DOG", profilePhotoAssetId: 14, mode: "GARDEN" },
    { name: "보리", species: "DOG", profilePhotoAssetId: 15 },
  ]);
});

test("#888-S5 결과를 확인하지 못한 등록은 같은 사진과 처음 고른 모드로 다시 보낸다", async () => {
  const bodies: unknown[] = [];
  const api = createPetManagementApi(createApiClient({
    async fetch(_url, options) {
      bodies.push(JSON.parse(String(options?.body)));
      if (bodies.length === 1) throw new TypeError("network");
      return Response.json({ petId: 85, name: "보리", tag: "b0ri", species: "DOG", mode: "GARDEN" });
    },
  }));
  const cache = { current: undefined as number | undefined };
  let prepared = 0;
  const send = () => registerPetWithPreparedPhoto(cache, async () => { prepared += 1; return 14; }, (assetId) => api.register(input, assetId, "GARDEN"));

  await assert.rejects(send(), { code: "PET_REGISTRATION_UNCONFIRMED" });
  const pet = await send();
  assert.equal(pet.mode, "GARDEN");
  assert.equal(prepared, 1);
  assert.deepEqual(bodies[0], bodies[1]);
});

test("#888-S6 진입 확인이 끝난 선택 상태로 시작 공간 단계를 정한다", () => {
  const flow = (status: Parameters<typeof registrationFlow>[0]["status"], requestedId: string | null = null, entryPending = false) =>
    registrationFlow({ status, requestedId }, entryPending);

  assert.equal(flow("ready", "1"), "direct");
  assert.equal(flow("unselected"), "direct");
  assert.equal(flow("empty"), "mode");
  for (const status of ["error", "forbidden", "missing"] as const) assert.equal(flow(status, "1"), "mode", status);
  assert.equal(flow("loading"), "pending");
  // 기억한 아이에 접근하지 못해 잠깐 unselected를 거쳐도 진입 확인 중이면 정하지 않는다
  assert.equal(flow("unselected", "7", true), "pending");
  assert.equal(flow("ready", "1", true), "pending");
});

test("#888-S5 사진 준비에서 실패하면 저장 전 실패로 표시해 사진을 다시 고르게 하고, 등록 요청의 실패는 표시하지 않는다", async () => {
  let registered = 0;
  const register = async () => { registered++; throw new ApplicationError("VALIDATION", "이름은 1~20자로 입력해 주세요."); };

  const decodeFailed = registrationForm(() => registerPetWithPreparedPhoto(
    { current: undefined },
    async () => { throw new Error("사진에서 위치 정보를 제거하지 못했어요. 다른 사진을 선택하거나 다시 시도해 주세요."); },
    () => register(),
  ));
  await decodeFailed.submit();
  assert.deepEqual(decodeFailed.states.at(-1), {
    status: "idle", message: "사진에서 위치 정보를 제거하지 못했어요. 다른 사진을 선택하거나 다시 시도해 주세요.", photoFailed: true,
  });
  assert.equal(registered, 0);

  // 사진 업로드가 로그인 만료로 실패하면 사진 문제가 아니라 로그인 안내다
  const loggedOut = registrationForm(() => registerPetWithPreparedPhoto(
    { current: undefined },
    async () => { throw new ApplicationError("UNAUTHORIZED", "로그인이 필요해요."); },
    () => register(),
  ));
  await loggedOut.submit();
  assert.deepEqual(loggedOut.states.at(-1), { status: "login-required", message: "로그인이 필요해요." });

  // 사진은 준비됐고 등록 요청이 거절되면 사진을 바꿀 일이 아니다
  const rejected = registrationForm(() => registerPetWithPreparedPhoto({ current: undefined }, async () => 14, () => register()));
  await rejected.submit();
  assert.deepEqual(rejected.states.at(-1), { status: "idle", message: "이름은 1~20자로 입력해 주세요." });
});
