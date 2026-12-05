import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";

test("#444-S1 위치를 남긴 원본은 다이어리 사진에만 보낼 수 있고 음성에는 위치 필드가 없다 (고침 #678: 사진별 동의를 보내지 않고 서버가 회원 위치 동의로 판단)", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createMediaUploadApi(createApiClient({ fetch: async (_url, options) => {
    const body = JSON.parse(String(options?.body)); bodies.push(body);
    return Response.json({ assetId: 8, petId: 7, purpose: "DIARY_ATTACHMENT", type: body.mimeType.startsWith("audio/") ? "AUDIO" : "IMAGE", status: "PENDING", expiresAt: "2027-01-01T00:00:00Z" });
  } }));
  const photo = new File(["image"], "photo.jpg", { type: "image/jpeg" }), audio = new File(["audio"], "voice.m4a", { type: "audio/mp4" });
  await api.create("7", photo);
  await api.create("7", photo, undefined, true);
  await api.create("7", audio);
  assert.deepEqual(bodies.map(body => "locationConsent" in body), [false, false, false], "사진별 동의를 보내지 않음(#678-S6)");
  await assert.rejects(api.create("7", audio, undefined, true), { code: "VALIDATION" });
  assert.equal(bodies.length, 3, "음성 위치 사용 요청은 네트워크로 보내지 않음");
});
