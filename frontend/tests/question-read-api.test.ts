import test from "node:test";
import assert from "node:assert/strict";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { createQuestionReadApi, questionReadFailure, questionReadRoute } from "../features/question/api/questionReadApi.ts";
const assignedAt = "2026-12-03T00:00:00Z";
const summary = { petId: 1, mode: "ACTIVE", promptId: 2, questionId: 3, question: "{name}의 오늘은?", sequence: 7, assignedAt, completedAt: null, answerCount: 2, myAnswerId: 5, canAnswer: false };
const answer = { petId: 1, mode: "ACTIVE", promptId: 2, questionId: 3, answerId: 5, question: summary.question, author: { memberId: 9, displayName: "엄마" }, content: "산책했어요", answeredAt: assignedAt, answeredDate: "2026-12-03", updatedAt: assignedAt, version: 0,
  attachments: [{ assetId: 8, type: "AUDIO", available: true, contentUrl: "/api/v1/questions/answers/5/attachments/8/content?petId=1", thumbnailUrl: null }] };
const page = (items: unknown[], index = 0) => ({ items, page: index, size: 10, totalElements: items.length, totalPages: 1 });
function setup(reply: (path: string, method: string) => unknown) {
  const requests: { path: string; method: string }[] = [];
  const http = createApiClient({ fetch: async (url, options) => { const path = String(url), method = options?.method ?? "GET"; requests.push({ path, method }); return Response.json(reply(path, method)); } });
  return { api: createQuestionReadApi(http), requests };
}
test("#514-S1/S2/S3 질문 조회·미배정 확보·본인 미리보기·가족 상세와 경로 분리", async () => {
  let empty = false;
  const { api, requests } = setup((path, method) => {
    if (path.includes("/current")) return { petId: 1, mode: "ACTIVE", prompt: empty && method === "GET" ? null : summary };
    if (path.includes("/answers/5")) return answer;
    if (path.includes("/prompts/2")) return { prompt: summary, answers: page([answer]) };
    return page([summary]);
  });
  assert.equal((await api.current("1", "ACTIVE")).prompt?.sequence, 7);
  assert.equal(requests.length, 1);
  empty = true;
  await api.current("1", "ACTIVE");
  assert.equal(requests.filter(r => r.method === "POST").length, 1);
  const history = await api.prompts("1", "ACTIVE");
  assert.equal(history.items[0].myAnswerId, "5");
  assert.equal((await api.preview("1", history.items[0], "9"))?.content, answer.content);
  assert.equal((await api.prompt("1", "2")).answers.items[0].attachments[0].contentUrl, answer.attachments[0].contentUrl);
  assert.equal((await api.answer("1", "5")).answeredDate, "2026-12-03");
  assert.equal(await api.preview("1", { ...history.items[0], myAnswerId: null }, "9"), null);
  assert.ok(!requests.some(r => /\/answers\?/.test(r.path)));
  assert.equal(questionReadRoute("/pets/1/questions/answers/new", "1"), null);
  assert.equal(questionReadRoute("/pets/1/questions/answers/5/edit", "1"), null);
  assert.equal(questionReadRoute("/pets/2/questions", "1"), null);
  assert.equal(questionReadRoute("/pets/1/questions/prompts/2", "1")?.kind, "prompt");
});
test("#514-S2/S3 [보안] 다른 가족 미리보기·아이·회차·첨부 URL과 잘못된 응답 거부", async () => {
  for (const bad of [{ ...answer, petId: 2 }, { ...answer, author: { memberId: 10, displayName: "아빠" } }, { ...answer, promptId: 99 }, { ...answer, attachments: [{ ...answer.attachments[0], contentUrl: "https://example.com/private" }] }]) {
    const { api } = setup(() => bad);
    await assert.rejects(api.preview("1", { ...summary, petId: "1", promptId: "2", questionId: "3", mode: "ACTIVE", myAnswerId: "5" }, "9"), /응답/);
  }
  const invalidCurrent = setup(() => ({ petId: 2, mode: "ACTIVE", prompt: null }));
  await assert.rejects(invalidCurrent.api.current("1", "ACTIVE"));
  assert.equal(invalidCurrent.requests.length, 1);
  await assert.rejects(setup(() => page([summary], 1)).api.prompts("1", "ACTIVE"));
  await assert.rejects(setup(() => ({ prompt: summary, answers: page([{ ...answer, promptId: 4 }]) })).api.prompt("1", "2"));
});
test("#514-S1 [외부] 현재 질문 조회 실패·중단 뒤 배정 요청을 보내지 않음", async () => {
  for (const [status, expected] of [[401, "SESSION_LOST"], [403, "FORBIDDEN"], [404, "NOT_FOUND"], [500, "RETRY"]] as const)
    assert.equal(questionReadFailure(new ApiError(status, "ERROR", "실패")), expected);
  assert.equal(questionReadFailure(new Error("네트워크 오류")), "RETRY");
  const requests: string[] = [];
  const api = createQuestionReadApi(createApiClient({ fetch: async (_url, options) => { requests.push(options?.method ?? "GET"); return Response.json({ code: "FORBIDDEN" }, { status: 403 }); } }));
  await assert.rejects(api.current("1", "ACTIVE"));
  assert.deepEqual(requests, ["GET"]);
  const controller = new AbortController();
  const interrupted = setup(() => { controller.abort(); return { petId: 1, mode: "ACTIVE", prompt: null }; });
  await assert.rejects(interrupted.api.current("1", "ACTIVE", controller.signal));
  assert.deepEqual(interrupted.requests.map(r => r.method), ["GET"]);
});
