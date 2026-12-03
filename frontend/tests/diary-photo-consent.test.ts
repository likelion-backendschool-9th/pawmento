import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { PHOTO_LOCATION_POLICY_VERSION } from "../features/media/types/PhotoLocationConsent.ts";

test("#444-S1 사진별 명시 동의만 v2로 발급하고 미동의 기본값과 음성 필드 생략을 유지한다", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createMediaUploadApi(createApiClient({ fetch: async (_url, options) => {
    const body = JSON.parse(String(options?.body)); bodies.push(body);
    return Response.json({ assetId: 8, petId: 7, purpose: "DIARY_ATTACHMENT", type: body.mimeType.startsWith("audio/") ? "AUDIO" : "IMAGE", status: "PENDING", expiresAt: "2027-01-01T00:00:00Z" });
  } }));
  const photo = new File(["image"], "photo.jpg", { type: "image/jpeg" }), audio = new File(["audio"], "voice.m4a", { type: "audio/mp4" });
  await api.create("7", photo);
  await api.create("7", photo, undefined, true);
  await api.create("7", photo, undefined, false);
  await api.create("7", audio);
  assert.deepEqual(bodies.map(body => body.locationConsent), [{ granted: false }, { granted: true, policyVersion: PHOTO_LOCATION_POLICY_VERSION }, { granted: false }, undefined]);
  assert.equal(PHOTO_LOCATION_POLICY_VERSION, "diary-photo-location-v2");
  await assert.rejects(api.create("7", audio, undefined, true), { code: "VALIDATION" });
  assert.equal(bodies.length, 4, "음성 위치 동의 요청은 네트워크로 보내지 않음");
});
