import assert from "node:assert/strict";
import test from "node:test";

import { createPetProfilePhotoApi } from "../features/pet/api/petProfilePhotoApi.ts";
import { uploadPetProfilePhoto } from "../features/pet/utils/petProfilePhoto.ts";

const original = new File(["original location metadata"], "original.jpg", { type: "image/jpeg" });
const cleaned = new File(["only encoded pixels"], "profile-photo.jpg", { type: "image/jpeg" });
const session = () => true;

test("#130-S11 위치 제거본만 보내고 READY를 확인한 뒤 등록된 반려동물에 연결한다", async () => {
  const paths: string[] = [];
  let inspections = 0;
  const api = createPetProfilePhotoApi(async (url, request) => {
    const path = String(url);
    paths.push(path);
    assert.equal(request?.credentials, "include");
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
        assert.equal(request?.method, "PUT");
        assert.equal(inspections, 2);
        assert.deepEqual(JSON.parse(String(request.body)), { assetId: 14 });
        return Response.json({});
      default:
        assert.fail(path);
    }
  });

  assert.equal(await uploadPetProfilePhoto(api, "42", original, async () => cleaned, session, async () => {}), true);
  assert.deepEqual(paths, [
    "/api/v1/media/uploads?petId=42",
    "/api/v1/media/14/content?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/media/14?petId=42",
    "/api/v1/pets/42/profile-photo",
  ]);
});

test("#130-S11 위치 정보 제거 실패 시 파일과 업로드 세션을 전송하지 않는다", async () => {
  const api = createPetProfilePhotoApi(async () => assert.fail("파일 전송이 발생했어요."));
  await assert.rejects(uploadPetProfilePhoto(api, "42", original, async () => {
    throw Error("사진에서 위치 정보를 제거하지 못했어요.");
  }, session), /위치 정보/);
});

test("#130-S11 검증 거절 또는 화면 이탈 뒤에는 기존 사진 연결을 바꾸지 않는다", async () => {
  for (const abandoned of [false, true]) {
    let current = true;
    const api = {
      create: async () => ({ assetId: 14 }),
      upload: async () => {},
      status: async () => {
        if (abandoned) current = false;
        return { status: abandoned ? "READY" : "REJECTED" };
      },
      connect: async () => assert.fail("검증에 실패했거나 화면을 떠난 뒤 연결을 변경했어요."),
    };
    const result = uploadPetProfilePhoto(api, "42", original, async () => cleaned, () => current);
    if (abandoned) assert.equal(await result, false);
    else await assert.rejects(result, /검증에 실패/);
  }
});
