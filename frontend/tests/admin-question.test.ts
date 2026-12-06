import assert from "node:assert/strict";
import test from "node:test";
import { createAdminQuestionApi } from "../features/question/api/adminQuestionApi.ts";
import { createHttpQuestionSource } from "../features/admin/api/adminQuestionSource.ts";
import { createPreviewQuestionSource } from "../features/admin/utils/adminPreviewData.ts";
import { draftAfterSave, parseQuestionPage, readQuestionSearch } from "../features/admin/utils/questionListState.ts";
import type { QuestionListFilter } from "../features/admin/types/adminQuestion.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

// 관리자 질문 API의 응답 DTO. 시나리오마다 필요한 칸만 바꾼다
const questionDto = (questionId: number, overrides: Record<string, unknown> = {}) => ({
  questionId, mode: "ACTIVE", content: `질문 ${questionId}`, enabled: true,
  createdAt: "2026-12-05T00:00:00Z", updatedAt: "2026-12-05T06:30:00Z", version: 0, ...overrides,
});
const pageDto = (items: unknown[], page: number, totalPages: number) => ({ items, page, size: 20, totalElements: totalPages * 20, totalPages });

type Call = { method: "GET" | "POST" | "PATCH"; path: string; body?: unknown };

function questionHttp(respond: (call: Call) => unknown) {
  const calls: Call[] = [];
  const run = async (call: Call) => {
    calls.push(call);
    const result = respond(call);
    if (result instanceof Error) throw result;
    return result;
  };
  const http = {
    get: (path: string) => run({ method: "GET", path }),
    post: (path: string, body: unknown) => run({ method: "POST", path, body }),
    patch: (path: string, body: unknown) => run({ method: "PATCH", path, body }),
  } as unknown as ApiClient;
  const api = createAdminQuestionApi(http);
  return { calls, api, source: createHttpQuestionSource(api) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    assert.ok(cause instanceof ApplicationError);
    return cause.code;
  }
  assert.fail("요청이 실패해야 한다");
};

test("#750-S1 조건은 mode·enabled·q·0부터 센 page로 보내고, 범위를 넘은 쪽은 마지막 쪽을 다시 읽는다", async () => {
  const { calls, source } = questionHttp(({ path }) => {
    if (path === "/admin/questions?mode=GARDEN&enabled=false&q=%EC%98%A4%EB%8A%98&page=1") return pageDto([questionDto(9, { mode: "GARDEN", enabled: false })], 1, 2);
    if (path === "/admin/questions?page=8") return pageDto([], 8, 3);
    if (path === "/admin/questions?page=2") return pageDto([questionDto(1)], 2, 3);
    return Error(`예상하지 못한 요청 ${path}`);
  });
  const filter: QuestionListFilter = { q: "오늘", mode: "정원", status: "비활성" };
  const second = await source.list(filter, 2);
  assert.deepEqual([second.page, second.pageCount], [2, 2]);
  assert.deepEqual(second.items[0], {
    id: 9, text: "질문 9", mode: "정원", enabled: false, createdAt: "2026.12.05 09:00", updatedAt: "2026.12.05 15:30", version: 0,
  });

  const overflow = await source.list({ q: "", mode: "전체", status: "전체" }, 9);
  assert.deepEqual([overflow.page, overflow.pageCount, overflow.items.map(({ id }) => id)], [3, 3, [1]]);
  assert.deepEqual(calls.map(({ path }) => path).slice(1), ["/admin/questions?page=8", "/admin/questions?page=2"]);
});

test("#750-S1 잘못된 주소 값은 요청 전에 정리해 400이 나지 않는다", () => {
  for (const value of [null, "", "abc", "0", "-1", "1.5", "2147483649", "99999999999"]) assert.equal(parseQuestionPage(value), 1, String(value));
  assert.equal(parseQuestionPage("2"), 2);
  assert.equal(parseQuestionPage("2147483648"), 2147483648);

  const unknown = readQuestionSearch(new URLSearchParams("mode=모름&status=모름&page=abc"));
  assert.deepEqual(unknown, { filter: { q: "", mode: "전체", status: "전체" }, page: 1, searchInvalid: false });
  const tooLong = readQuestionSearch(new URLSearchParams({ q: "가".repeat(301), mode: "일상", page: "2" }));
  assert.deepEqual(tooLong, { filter: { q: "", mode: "일상", status: "전체" }, page: 2, searchInvalid: true },
    "301자 검색어는 검색 없이 조회하고 입력 오류를 알린다");
  assert.equal(readQuestionSearch(new URLSearchParams({ q: ` ${"가".repeat(300)} ` })).filter.q, "가".repeat(300));
});

test("#750-S1 응답 모양이 다르면 기본값으로 바꾸지 않고 오류로 처리한다", async () => {
  for (const item of [questionDto(1, { mode: "LEGACY" }), questionDto(1, { version: "1" }), questionDto(0), questionDto(1, { createdAt: "어제" })]) {
    const { source } = questionHttp(() => pageDto([item], 0, 1));
    assert.equal(await codeOf(source.list({ q: "", mode: "전체", status: "전체" }, 1)), "INVALID_RESPONSE");
  }
  const { source } = questionHttp(() => ({ items: [], page: 0 }));
  assert.equal(await codeOf(source.list({ q: "", mode: "전체", status: "전체" }, 1)), "INVALID_RESPONSE");
});

test("#750-S2 등록은 GARDEN과 문구, 수정은 content와 읽은 version, 활성 전환은 enabled와 version만 보낸다", async () => {
  const { calls, source } = questionHttp(({ method, path }) => {
    if (method === "POST") return questionDto(31, { mode: "GARDEN", content: "처음 만난 날은?" });
    if (method === "PATCH" && path === "/admin/questions/31") return questionDto(31, { mode: "GARDEN", version: 1, enabled: false });
    return Error(`예상하지 못한 요청 ${path}`);
  });
  const created = await source.create("정원", "처음 만난 날은?");
  assert.deepEqual([created.id, created.mode, created.text], [31, "정원", "처음 만난 날은?"]);
  await source.update(31, 0, { text: "처음 만난 날은 어떤 하루였나요?" });
  const disabled = await source.update(31, 1, { enabled: false });
  assert.deepEqual([disabled.enabled, disabled.version], [false, 1]);
  assert.deepEqual(calls.map(({ method, path, body }) => [method, path, body]), [
    ["POST", "/admin/questions", { mode: "GARDEN", content: "처음 만난 날은?" }],
    ["PATCH", "/admin/questions/31", { content: "처음 만난 날은 어떤 하루였나요?", version: 0 }],
    ["PATCH", "/admin/questions/31", { enabled: false, version: 1 }],
  ]);
  // 저장 응답 전에 입력칸을 더 고쳤으면 성공 응답이 고친 문구를 덮지 않는다 (#830 리뷰)
  assert.equal(draftAfterSave("  문구 A ", "  문구 A ", "문구 A"), "문구 A", "그대로면 저장된 문구로 맞춘다");
  assert.equal(draftAfterSave("문구 B", "  문구 A ", "문구 A"), "문구 B", "고쳤으면 고친 문구를 남긴다");
});

test("#750-S3 HTTP 상태는 화면이 구분하는 오류 코드로 바뀐다", async () => {
  const statuses: [number, string][] = [[400, "VALIDATION"], [401, "UNAUTHORIZED"], [403, "FORBIDDEN"], [404, "NOT_FOUND"], [409, "CONFLICT"], [500, "REQUEST_FAILED"]];
  for (const [status, code] of statuses) {
    const { source } = questionHttp(() => new ApiError(status, "ANY", "실패"));
    assert.equal(await codeOf(source.update(1, 0, { text: "문구" })), code, String(status));
    assert.equal(await codeOf(source.get(1)), code, String(status));
  }
});

test("#750-S3 데모 출처도 같은 오류 코드로 충돌을 알리고, 최신 조회의 version으로 다시 저장된다", async () => {
  const source = createPreviewQuestionSource();
  const read = await source.get(3);
  await source.simulateOtherEdit!(3);
  assert.equal(await codeOf(source.update(3, read.version, { text: "오래된 버전" })), "CONFLICT");
  const latest = await source.get(3);
  assert.equal(latest.version, read.version + 1);
  const saved = await source.update(3, latest.version, { text: "다시 저장한 문구" });
  assert.deepEqual([saved.text, saved.version], ["다시 저장한 문구", latest.version + 1]);
  assert.equal(await codeOf(source.get(999)), "NOT_FOUND");
  assert.equal(await codeOf(source.create("일상", "   ")), "VALIDATION");
  // 데모 출처는 서로 독립이라 초기화하면 변경이 남지 않는다
  assert.equal((await createPreviewQuestionSource().get(3)).version, 0);
});
