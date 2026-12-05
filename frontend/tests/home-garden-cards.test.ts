import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createDiaryReadApi } from "../features/diary/api/diaryReadApi.ts";
import { createQuestionReadApi } from "../features/question/api/questionReadApi.ts";
import { createGardenMemoryApi } from "../features/garden/api/gardenMemoryApi.ts";
import { createDailyHomeCards } from "../features/pet/utils/dailyHomeCards.ts";
import { createGardenMemoryPicker } from "../features/garden/utils/gardenMemoryPicker.ts";

// 시나리오는 docs/garden/home-data.md(#692-S4·S5·S9)에 있다. 이슈 #721

const assignedAt = "2026-12-05T00:00:00Z";
const prompt = { promptId: 2, questionId: 3, question: "오늘 가장 즐거웠던 순간은?", sequence: 4, assignedAt };
const summary = (petId: number, count = 1) => ({ petId, today: "2026-12-05", count,
  photos: count ? [{ diaryId: 31, title: "첫 눈", recordedDate: "2026-12-01", thumbnailUrl: `/api/v1/diaries/31/attachments/88/thumbnail?petId=${petId}` }] : [],
  onThisDay: [] });
const settle = () => new Promise((done) => setImmediate(done));

// 홈은 실제 API 함수로 카드를 만든다. 요청 경로·메서드를 남기고, reply가 돌려준 값이나 오류로 답한다
function home(reply: (path: string, method: string) => unknown | Promise<unknown>) {
  const requests: { path: string; method: string }[] = [];
  const http = createApiClient({ fetch: async (url, options) => {
    const path = String(url), method = options?.method ?? "GET";
    requests.push({ path, method });
    const body = await reply(path, method);
    return body instanceof Response ? body : Response.json(body);
  } });
  const diary = createDiaryReadApi(http), question = createQuestionReadApi(http);
  const cards = createDailyHomeCards({ summary: diary.summary, currentOnly: question.currentOnly, myAnswer: question.myAnswer });
  return { cards, requests };
}

test("#692-S4 질문 카드는 현재 질문을 GET으로만 읽어 배정하지 않고, 답변은 요청한 회원 본인 것만 묻는다", async () => {
  let assigned = false;
  const { cards, requests } = home((path) => {
    if (path.includes("/prompts/current")) return { petId: 1, mode: "ACTIVE", prompt: assigned ? prompt : null };
    if (path.includes("/questions/answers")) return { items: [], page: 0, size: 1, totalElements: 0, totalPages: 0 };
    return summary(1);
  });
  cards.open("7", "1"); await settle();
  assert.deepEqual(cards.getSnapshot().question, { status: "ready", value: { prompt: null, answer: null } }, "배정 전이면 질문 화면으로 가는 안내");
  assert.deepEqual(requests.filter((r) => r.path.includes("/questions/")).map((r) => `${r.method} ${r.path}`),
    ["GET /api/v1/questions/prompts/current?petId=1"], "POST 0번, 답변 요청 없음");

  // 배정됐고 가족 9만 답했다. 요청한 회원 7의 답변만 묻고, 없으면 답변 없음으로 보인다
  assigned = true; requests.length = 0;
  cards.close(); cards.open("7", "1"); await settle();
  const answerRequest = requests.find((r) => r.path.includes("/questions/answers"));
  assert.equal(new URL(answerRequest!.path, "http://x").searchParams.get("authorMemberId"), "7");
  assert.deepEqual(cards.getSnapshot().question, { status: "ready", value: { prompt: { ...prompt, promptId: "2", questionId: "3" }, answer: null } });
  assert.equal(requests.some((r) => r.method !== "GET"), false);
});

test("#692-S5 요약 실패는 0건이 아니라 실패로 남고 질문 카드는 정상이며, 아이가 바뀐 뒤 늦게 온 응답은 새 아이에 쓰지 않는다", async () => {
  const late: Record<string, (value: unknown) => void> = {};
  let failSummary = true;
  const { cards, requests } = home((path) => {
    if (path.includes("/prompts/current")) return { petId: Number(new URL(path, "http://x").searchParams.get("petId")), mode: "ACTIVE", prompt: null };
    if (path.includes("petId=2")) return new Promise((done) => { late["2"] = done; });
    if (failSummary) return new Response(JSON.stringify({ code: "UNAVAILABLE", message: "잠시 뒤" }), { status: 503 });
    return summary(Number(new URL(path, "http://x").searchParams.get("petId")), 0);
  });
  cards.open("7", "1"); await settle();
  assert.deepEqual(cards.getSnapshot().summary, { status: "failed" }, "실패를 0건으로 보지 않음");
  assert.equal(cards.getSnapshot().question.status, "ready", "다른 카드는 정상");
  failSummary = false; cards.retry("summary"); await settle();
  assert.deepEqual(cards.getSnapshot().summary, { status: "ready", value: { petId: "1", today: "2026-12-05", count: 0, photos: [], onThisDay: [] } });

  // 아이 2의 요약이 늦는 사이 아이 3으로 옮긴다. 늦게 온 아이 2의 응답은 쓰지 않는다
  cards.open("7", "2"); await settle();
  cards.open("7", "3"); await settle();
  late["2"](summary(2, 5)); await settle();
  assert.equal(cards.getSnapshot().key, "7:3");
  const moved = cards.getSnapshot().summary;
  assert.equal(moved.status === "ready" ? moved.value.petId : moved.status, "3", "아이 3의 요약만");
  // 일상 홈은 정원 무작위 기억 API를 부르지 않는다(#692-S9)
  assert.equal(requests.some((r) => r.path.includes("/garden/")), false);
});

test("#692-S9 나비를 누를 때마다 한 번 부르고 방금 받은 기억을 제외로 보내며, 빈 기억·실패·늦은 응답을 구분한다", async () => {
  const requests: string[] = [];
  const replies: ((value: Response) => void)[] = [];
  const http = createApiClient({ fetch: async (url) => { requests.push(String(url)); return new Promise<Response>((done) => replies.push(done)); } });
  const picker = createGardenMemoryPicker(createGardenMemoryApi(http));
  const memory = { type: "DIARY", id: 31, mode: null, title: "첫 눈", excerpt: "눈이 왔다", authorName: "엄마", date: "2026-12-01",
    thumbnailUrl: "/api/v1/diaries/31/attachments/88/thumbnail?petId=1", hasAudio: true };
  const answer = (body: unknown) => replies.shift()!(Response.json(body));

  assert.equal(requests.length, 0, "모달을 열기 전에는 부르지 않음");
  picker.reveal("7", "1"); await settle();
  assert.equal(picker.getSnapshot().status, "loading");
  answer({ candidates: 2, memory }); await settle();
  assert.deepEqual(picker.getSnapshot(), { status: "ready", memory: { ...memory, id: "31" } });
  picker.reveal("7", "1"); await settle();
  assert.deepEqual(requests, ["/api/v1/garden/memories/random?petId=1", "/api/v1/garden/memories/random?petId=1&excludeType=DIARY&excludeId=31"]);
  answer({ candidates: 0, memory: null }); await settle();
  assert.deepEqual(picker.getSnapshot(), { status: "empty" });

  picker.reveal("7", "1"); await settle();
  replies.shift()!(new Response(JSON.stringify({ code: "UNAVAILABLE" }), { status: 503 })); await settle();
  assert.deepEqual(picker.getSnapshot(), { status: "failed" });

  // 다른 아이로 바뀐 뒤 늦게 온 이전 응답은 모달에 쓰지 않고, 새 아이에는 이전 아이의 제외를 보내지 않는다
  picker.reveal("7", "1"); await settle();
  picker.reset();
  picker.reveal("7", "2"); await settle();
  assert.equal(requests.at(-1), "/api/v1/garden/memories/random?petId=2");
  answer({ candidates: 1, memory }); await settle();
  assert.equal(picker.getSnapshot().status, "loading", "이전 아이의 늦은 응답");
});
