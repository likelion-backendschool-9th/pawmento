import test from "node:test";
import assert from "node:assert/strict";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { createQuestionWriteApi, questionWriteFailure } from "../features/question/api/questionWriteApi.ts";
import { questionActions, questionWriteRoute } from "../features/question/utils/questionWriteView.ts";
import type { ServerAnswer } from "../features/question/types/QuestionRead.ts";
const time = "2026-12-03T00:00:00Z";
const dto = { answerId: 5, petId: 1, promptId: 2, mode: "ACTIVE", questionId: 3, question: "오늘의 질문", author: { memberId: 9, displayName: "엄마" }, content: "답변", answeredAt: time, answeredDate: "2026-12-03", updatedAt: time, version: 4, attachments: [{ assetId: 8, type: "IMAGE", available: false, contentUrl: null, thumbnailUrl: null }] };

test("#514-S4 텍스트 생성·수정·삭제는 원래 버전과 최소 body로 요청하고 기존 unavailable 첨부를 보존한다", async () => {
  const calls: { url: string; init: RequestInit }[] = [];
  const api = createQuestionWriteApi(createApiClient({ fetch: async (url, init) => {
    calls.push({ url: String(url), init: init! });
    if (init?.method === "DELETE") return new Response(null, { status: 204 });
    return Response.json(init?.method === "POST" ? { answer: dto, completedNow: true, nextAssignmentRequired: true } : { ...dto, version: 5 });
  } }));
  const created = await api.create("1", "2", "답변");
  assert.equal(created.answer.answerId, "5"); assert.equal(created.nextAssignmentRequired, true);
  assert.equal((await api.edit("1", "5", 4, "수정한 답변")).attachments[0].available, false);
  await api.delete("1", "5", 4);
  assert.deepEqual(calls.map(c => [c.init.method, c.url]), [["POST", "/api/v1/questions/prompts/2/answers?petId=1"], ["PATCH", "/api/v1/questions/answers/5?petId=1"], ["DELETE", "/api/v1/questions/answers/5?petId=1&version=4"]]);
  assert.deepEqual(calls.slice(0, 2).map(c => JSON.parse(String(c.init.body))), [{ content: "답변" }, { content: "수정한 답변", version: 4 }]);
  assert.ok(calls.every(c => c.init.credentials === "include"));
  await assert.rejects(api.edit("1", "5", -1, "답변")); await assert.rejects(api.create("1", "2", " "));
  assert.equal(calls.length, 3, "잘못된 입력을 외부에 쓰지 않음");
  assert.equal(questionWriteRoute("/pets/1/questions")?.kind, "current");
  assert.equal(questionWriteRoute("/pets/1/questions/answers/new")?.kind, "new");
  assert.equal(questionWriteRoute("/pets/1/questions/answers/5/edit")?.kind, "edit");
  assert.equal(questionWriteRoute("/pets/1/questions/answers/new/edit"), null);
});
test("#514-S4 [보안] 본인 편집·소유주 타인 삭제·이전 모드 읽기 전용과 응답 관계를 구분한다", async () => {
  const answer = { ...dto, answerId: "5", petId: "1", promptId: "2", questionId: "3", mode: "ACTIVE", author: { memberId: "9", displayName: "엄마" }, attachments: [] } as ServerAnswer;
  const family = { id: "1", mode: "ACTIVE", accessRole: "FAMILY" } as const;
  assert.deepEqual(questionActions("9", family, answer), { edit: true, delete: true });
  assert.deepEqual(questionActions("10", family, answer), { edit: false, delete: false });
  assert.deepEqual(questionActions("10", { ...family, accessRole: "OWNER" }, answer), { edit: false, delete: true });
  assert.deepEqual(questionActions("9", { ...family, mode: "GARDEN" }, answer), { edit: false, delete: false });
  assert.deepEqual(questionActions("9", { ...family, id: "2" }, answer), { edit: false, delete: false });
  const api = createQuestionWriteApi(createApiClient({ fetch: async () => Response.json({ answer: { ...dto, promptId: 99 }, completedNow: true, nextAssignmentRequired: true }) }));
  await assert.rejects(api.create("1", "2", "답변"), { code: "INVALID_RESPONSE" });
  const stale = createQuestionWriteApi(createApiClient({ fetch: async () => Response.json(dto) }));
  await assert.rejects(stale.edit("1", "5", 4, "답변"), { code: "INVALID_RESPONSE" });
});
test("#514-S5 [외부] 응답 유실은 삭제도 포함해 불명확하며 409·권한 실패와 구분한다", async () => {
  const requests: string[] = [];
  const api = createQuestionWriteApi(createApiClient({ fetch: async (_url, init) => { requests.push(init!.method!); throw new TypeError("network"); } }));
  for (const request of [() => api.create("1", "2", "답변"), () => api.edit("1", "5", 4, "답변"), () => api.delete("1", "5", 4)]) {
    await assert.rejects(request(), cause => questionWriteFailure(cause) === "unknown");
  }
  assert.deepEqual(requests, ["POST", "PATCH", "DELETE"], "API 클라이언트가 쓰기를 자동 재시도하지 않음");
  for (const [status, expected] of [[401, "unauthorized"], [403, "forbidden"], [404, "missing"], [409, "conflict"], [400, "invalid"], [503, "unknown"]] as const) assert.equal(questionWriteFailure(new ApiError(status, "ERROR", "error")), expected);
});
