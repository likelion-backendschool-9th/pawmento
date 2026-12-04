import test from "node:test";
import assert from "node:assert/strict";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

const purpose = "COMMUNITY_POST_ATTACHMENT";
const photo = new File(["jpeg"], "photo.jpg", { type: "image/jpeg" });
const path = "/api/v1/media/11";
const pending = {
  assetId: 11,
  petId: null,
  purpose,
  type: "IMAGE",
  status: "PENDING",
  expiresAt: "2030-01-01T00:00:00Z",
  contentPath: `${path}/content`,
  statusPath: path,
  previewPath: null,
  thumbnailPath: null,
};
const ready = {
  ...pending,
  status: "READY",
  mimeType: "image/jpeg",
  sizeBytes: photo.size,
  previewPath: `${path}/preview`,
  thumbnailPath: `${path}/thumbnail`,
};

test("#605-S1 커뮤니티 사진은 petId 없이 업로드를 시작·전송·조회·취소한다", async () => {
  const requests: { url: string; method?: string; body?: RequestInit["body"] }[] = [];
  const http = createApiClient({ baseUrl: "", fetch: async (url, init) => {
    requests.push({ url: String(url), method: init?.method, body: init?.body });
    if (init?.method === "DELETE") return new Response(null, { status: 202 });
    if (init?.method === "GET") return Response.json(ready);
    if (init?.body instanceof FormData) {
      return Response.json({ ...pending, status: "PROCESSING" }, { status: 202 });
    }
    return Response.json(pending, { status: 201 });
  } });
  const api = createMediaUploadApi(http, purpose);

  const created = await api.create(null, photo);
  const uploaded = await api.upload(null, created.assetId, photo);
  const status = await api.get(null, created.assetId);
  await api.cancel(null, created.assetId);

  assert.deepEqual(requests.map(({ method, url }) => [method, url]), [
    ["POST", "/media/uploads"],
    ["POST", "/media/11/content"],
    ["GET", "/media/11"],
    ["DELETE", "/media/11"],
  ]);
  assert.deepEqual(JSON.parse(String(requests[0].body)), {
    purpose,
    filename: "photo.jpg",
    mimeType: "image/jpeg",
    sizeBytes: photo.size,
  });
  const form = requests[1].body;
  assert.deepEqual(form instanceof FormData ? [...form.entries()] : form, [["file", photo]]);
  assert.deepEqual([created, uploaded, status].map(({ status, petId }) => [status, petId]), [
    ["PENDING", null], ["PROCESSING", null], ["READY", null],
  ]);
});

test("#605-S1 커뮤니티 응답의 petId와 쿼리 경로를 거절하고 일기·답변 사진에는 petId를 요구한다", async () => {
  const invalidResponses = {
    petId: { ...ready, petId: 7 },
    contentPath: { ...ready, contentPath: `${ready.contentPath}?petId=null` },
    statusPath: { ...ready, statusPath: `${ready.statusPath}?petId=7` },
    previewPath: { ...ready, previewPath: `${ready.previewPath}?petId=7` },
    thumbnailPath: { ...ready, thumbnailPath: `${ready.thumbnailPath}?petId=7` },
  };
  for (const [key, response] of Object.entries(invalidResponses)) {
    const api = createMediaUploadApi(createApiClient({ fetch: async () => Response.json(response) }), purpose);
    await assert.rejects(api.get(null, "11"), { code: "INVALID_RESPONSE" }, key);
  }

  let sent = false;
  const http = createApiClient({ fetch: async () => {
    sent = true;
    return Response.json(pending);
  } });
  await assert.rejects(createMediaUploadApi(http).create(null, photo), { code: "VALIDATION" });
  await assert.rejects(createMediaUploadApi(http, "QUESTION_ANSWER_ATTACHMENT").create(null, photo), { code: "VALIDATION" });
  assert.equal(sent, false);
});
