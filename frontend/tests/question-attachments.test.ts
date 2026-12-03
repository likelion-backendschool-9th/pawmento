import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { createQuestionWriteApi } from "../features/question/api/questionWriteApi.ts";
const asset = (purpose = "QUESTION_ANSWER_ATTACHMENT", type = "IMAGE", status = "PENDING") => ({ assetId: 81, petId: 1, purpose, type, status, expiresAt: "2030-01-01T00:00:00Z", mimeType: status === "READY" ? type === "IMAGE" ? "image/png" : "audio/mp4" : null, sizeBytes: status === "READY" ? 12 : null, durationMs: type === "AUDIO" ? 1000 : null });
const answer = { answerId: 5, petId: 1, promptId: 2, mode: "ACTIVE", questionId: 3, question: "질문", author: { memberId: 9, displayName: "나" }, content: "답변", answeredAt: "2026-12-03T00:00:00Z", answeredDate: "2026-12-03", updatedAt: "2026-12-03T00:00:00Z", version: 5, attachments: [] };

test("#514-S7 질문 파일은 전용 용도로 예약·전송·상태 확인하고 GPS 동의를 보내지 않는다", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createMediaUploadApi(createApiClient({ fetch: async (_url, init) => {
    assert.equal(init?.credentials, "include");
    if (init?.body instanceof FormData) { assert.deepEqual([...init.body.keys()], ["file"]); return Response.json(asset("QUESTION_ANSWER_ATTACHMENT", "IMAGE", "READY")); }
    if (init?.method === "POST") { bodies.push(JSON.parse(String(init.body))); return Response.json(asset()); }
    return Response.json(asset("QUESTION_ANSWER_ATTACHMENT", "IMAGE", "READY"));
  } }), "QUESTION_ANSWER_ATTACHMENT");
  const file = new File(["png"], "photo.png", { type: "image/png" });
  assert.equal((await api.create("1", file)).purpose, "QUESTION_ANSWER_ATTACHMENT");
  assert.equal((await api.upload("1", "81", file)).status, "READY");
  assert.equal((await api.get("1", "81", undefined, "IMAGE")).status, "READY");
  assert.deepEqual(bodies, [{ purpose: "QUESTION_ANSWER_ATTACHMENT", filename: "photo.png", mimeType: "image/png", sizeBytes: 3 }]);
  await assert.rejects(api.create("1", file, undefined, true), { code: "VALIDATION" });
  assert.equal(bodies.length, 1, "질문 GPS 사용 요청은 외부에 전송하지 않음");
});

test("#514-S7 [보안] 다른 용도·아이·유형·15MB/5분 초과 응답을 첨부로 받지 않는다", async () => {
  for (const dto of [asset("DIARY_ATTACHMENT"), { ...asset(), petId: 2 }, asset("QUESTION_ANSWER_ATTACHMENT", "AUDIO"), { ...asset("QUESTION_ANSWER_ATTACHMENT", "IMAGE", "READY"), sizeBytes: 15728641 }]) {
    const api = createMediaUploadApi(createApiClient({ fetch: async () => Response.json(dto) }), "QUESTION_ANSWER_ATTACHMENT");
    await assert.rejects(api.get("1", "81", undefined, "IMAGE"), { code: "INVALID_RESPONSE" });
  }
  const api = createMediaUploadApi(createApiClient({ fetch: async () => Response.json({ ...asset("QUESTION_ANSWER_ATTACHMENT", "AUDIO", "READY"), durationMs: 300001 }) }), "QUESTION_ANSWER_ATTACHMENT");
  await assert.rejects(api.get("1", "81", undefined, "AUDIO"), { code: "INVALID_RESPONSE" });
});

test("#514-S4 답변 첨부 변경은 전체 ID·빈 배열을 보내고 미변경은 생략하며 잘못된 ID를 외부에 쓰지 않는다", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createQuestionWriteApi(createApiClient({ fetch: async (_url, init) => {
    bodies.push(JSON.parse(String(init?.body)));
    return Response.json(init?.method === "POST" ? { answer, completedNow: true, nextAssignmentRequired: true } : answer);
  } }));
  await api.create("1", "2", "답변", ["81"]);
  await api.edit("1", "5", 4, "답변");
  await api.edit("1", "5", 4, "답변", ["81", "82"]);
  await api.edit("1", "5", 4, undefined, []);
  assert.deepEqual(bodies, [{ content: "답변", attachmentIds: [81] }, { content: "답변", version: 4 }, { content: "답변", version: 4, attachmentIds: [81, 82] }, { version: 4, attachmentIds: [] }]);
  for (const ids of [["81", "81"], ["../81"], ["9007199254740993"], new Array<string>(1), ["1", "2", "3", "4", "5", "6"]]) {
    await assert.rejects(api.create("1", "2", "답변", ids), { code: "VALIDATION" });
  }
  assert.equal(bodies.length, 4);
});
