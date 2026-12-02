import assert from "node:assert/strict";
import test from "node:test";

import { createPetProfilePhotoApi } from "../features/pet/api/petProfilePhotoApi.ts";
import { uploadPetProfilePhoto } from "../features/pet/utils/petProfilePhoto.ts";

const original = new File(["original location metadata"], "original.jpg", { type: "image/jpeg" });
const cleaned = new File(["only encoded pixels"], "profile-photo.jpg", { type: "image/jpeg" });
const uploadSession = () => ({ petId: "42", original });
const noWait = async () => {};

test("#130-S11 AbortSignal.any 없이 위치 제거본을 올리고 READY 사진을 연결·제거한다", async (context) => {
  const descriptor = Object.getOwnPropertyDescriptor(AbortSignal, "any")!;
  Object.defineProperty(AbortSignal, "any", { ...descriptor, value: undefined });
  context.after(() => Object.defineProperty(AbortSignal, "any", descriptor));
  const signal = new AbortController().signal;
  const paths: string[] = [];
  let inspections = 0;
  const api = createPetProfilePhotoApi(async (url, request) => {
    const path = String(url);
    paths.push(path);
    assert.ok(request?.signal);
    assert.equal(request.credentials, "include");
    switch (path) {
      case "/api/v1/media/uploads?petId=42":
        assert.deepEqual(JSON.parse(String(request?.body)), {
          purpose: "PET_PROFILE", filename: cleaned.name, mimeType: cleaned.type, sizeBytes: cleaned.size,
          locationConsent: { granted: false },
        });
        return Response.json({ assetId: 14 }, { status: 201 });
      case "/api/v1/media/14/content?petId=42": {
        const headers = new Headers(request?.headers);
        assert.equal(headers.has("Content-Type"), false);
        assert.equal(headers.get("X-Pawmento-Upload"), "1");
        assert.ok(request?.body instanceof FormData);
        const file = request.body.get("file");
        assert.ok(file instanceof File);
        assert.equal(await file.text(), await cleaned.text());
        return new Response(null, { status: 202 });
      }
      case "/api/v1/media/14?petId=42":
        inspections++;
        return Response.json({ status: inspections === 1 ? "PROCESSING" : "READY" });
      case "/api/v1/pets/42/profile-photo":
        if (request.method === "DELETE") return new Response(null, { status: 204 });
        assert.equal(request.method, "PUT");
        assert.equal(inspections, 2);
        assert.deepEqual(JSON.parse(String(request.body)), { assetId: 14 });
        return Response.json({});
      default:
        assert.fail(path);
    }
  }, signal);

  await uploadPetProfilePhoto(api, uploadSession(), async () => cleaned, signal, noWait);
  await api.remove("42");
  assert.deepEqual(paths, [
    "/api/v1/media/uploads?petId=42",
    "/api/v1/media/14/content?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/pets/42/profile-photo",
    "/api/v1/pets/42/profile-photo",
  ]);
});

test("#130-S11 위치 정보 제거 실패 시 파일과 업로드 세션을 전송하지 않는다", async () => {
  const api = createPetProfilePhotoApi(async () => assert.fail("파일 전송이 발생했어요."));
  await assert.rejects(uploadPetProfilePhoto(api, uploadSession(), async () => {
    throw Error("사진에서 위치 정보를 제거하지 못했어요.");
  }, new AbortController().signal), /위치 정보/);
});

test("#130-S11 [외부] 검증이 거절된 사진은 연결하지 않고 다음에 새 세션을 사용한다", async () => {
  const session = uploadSession();
  let created = 0;
  const api = {
    create: async () => ({ assetId: ++created }),
    upload: async () => {},
    status: async () => ({ status: "REJECTED" }),
    connect: async () => assert.fail("검증이 거절된 사진을 연결했어요."),
  };
  for (let attempt = 1; attempt <= 2; attempt++) {
    await assert.rejects(uploadPetProfilePhoto(api, session, async () => cleaned, new AbortController().signal), /검증에 실패/);
    assert.equal(created, attempt);
  }
});

function waitForAbort(signal?: AbortSignal | null): Promise<never> {
  assert.ok(signal);
  return new Promise((_, reject) => {
    signal.throwIfAborted();
    signal.addEventListener("abort", () => reject(signal.reason), { once: true });
  });
}

test("#130-S11 [외부] 상태 조회가 시간 초과되면 같은 업로드의 READY 결과를 이어서 연결한다", async () => {
  const session = uploadSession();
  const paths: string[] = [];
  const signal = new AbortController().signal;
  let statusRequests = 0;
  const api = createPetProfilePhotoApi(async (url, request) => {
    const path = String(url);
    paths.push(path);
    switch (path) {
      case "/api/v1/media/uploads?petId=42":
        return Response.json({ assetId: 14 }, { status: 201 });
      case "/api/v1/media/14/content?petId=42":
        return new Response(null, { status: 202 });
      case "/api/v1/media/14?petId=42":
        if (++statusRequests === 1) return waitForAbort(request?.signal);
        return Response.json({ status: "READY" });
      case "/api/v1/pets/42/profile-photo":
        assert.deepEqual(JSON.parse(String(request?.body)), { assetId: 14 });
        return Response.json({});
      default:
        assert.fail(path);
    }
  }, signal, 100);
  await assert.rejects(uploadPetProfilePhoto(api, session, async () => cleaned, signal, noWait), /시간이 초과/);
  await uploadPetProfilePhoto(api, session, async () => assert.fail("같은 사진을 다시 변환했어요."), signal, noWait);
  assert.deepEqual(paths, [
    "/api/v1/media/uploads?petId=42",
    "/api/v1/media/14/content?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/pets/42/profile-photo",
  ]);
});

test("#130-S11 [외부] 화면을 떠나면 진행 중인 조회를 취소하고 사진을 연결하지 않는다", async () => {
  const controller = new AbortController();
  const session = { ...uploadSession(), pending: { assetId: 14, file: cleaned } };
  const paths: string[] = [];
  const api = createPetProfilePhotoApi((url, request) => {
    paths.push(String(url));
    const response = waitForAbort(request?.signal);
    controller.abort();
    return response;
  }, controller.signal);

  await assert.rejects(uploadPetProfilePhoto(api, session, async () => cleaned, controller.signal), { name: "AbortError" });
  assert.deepEqual(paths, ["/api/v1/media/14?petId=42"]);
});


test("#130-S11 [외부] 공통 multipart 요청이 업로드 거절 시 기존 오류 구분을 유지한다", async () => {
  for (const [status, code] of [[401, "UNAUTHORIZED"], [403, "PHOTO_UPLOAD_FAILED"], [413, "PHOTO_UPLOAD_FAILED"]] as const) {
    const api = createPetProfilePhotoApi(async (url, request) => {
      assert.equal(String(url), "/api/v1/media/14/content?petId=42");
      const headers = new Headers(request?.headers);
      assert.equal(headers.get("X-Pawmento-Upload"), "1");
      assert.equal(headers.get("Accept"), "application/json");
      assert.equal(headers.has("Content-Type"), false);
      assert.deepEqual([...(request!.body as FormData).keys()], ["file"]);
      return Response.json({ message: "서버에서 업로드를 거절했어요." }, { status });
    });
    await assert.rejects(api.upload("42", 14, cleaned), { code, message: "서버에서 업로드를 거절했어요." });
  }
});
