import assert from "node:assert/strict";
import test from "node:test";
import { createHttpNoticeSource } from "../features/admin/api/adminNoticeSource.ts";
import {
  checkNoticeDraft, noticeErrorField, noticeLength, noticeSearch, readNoticeSearch,
} from "../features/admin/utils/noticeListState.ts";
import { createPreviewNoticeSource, previewNotices } from "../features/admin/utils/noticePreviewData.ts";
import { createAdminNoticeApi } from "../features/notice/api/adminNoticeApi.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const noticeDto = (overrides: Record<string, unknown> = {}) => ({
  noticeId: 7, title: "점검 안내", body: "첫 문단\n\n둘째 문단", createdAt: "2026-12-09T01:05:00Z", createdBy: 1,
  updatedAt: null, updatedBy: null, version: 0, ...overrides,
});
const pageDto = (items: unknown[], overrides: Record<string, unknown> = {}) => ({
  items, page: 0, size: 20, totalElements: items.length, totalPages: items.length ? 1 : 0, ...overrides,
});

function noticeHttp(respond: (method: string, path: string, body?: unknown) => unknown) {
  const calls: unknown[][] = [];
  const call = async (method: string, path: string, body?: unknown) => {
    calls.push(body === undefined ? [method, path] : [method, path, body]);
    const result = respond(method, path, body);
    if (result instanceof Error) throw result;
    return result;
  };
  const http = {
    get: (path: string) => call("GET", path),
    post: (path: string, body?: unknown) => call("POST", path, body),
    put: (path: string, body?: unknown) => call("PUT", path, body),
    delete: (path: string) => call("DELETE", path),
  } as unknown as ApiClient;
  return { calls, api: createAdminNoticeApi(http) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return cause instanceof ApplicationError ? cause.code : "unknown";
  }
  assert.fail("요청이 실패해야 한다");
};

test("#1065-S1 주소의 페이지는 1부터 세고 잘못된 값은 1페이지이며, 고른 공지는 notice로 둔다", () => {
  assert.deepEqual(readNoticeSearch(new URLSearchParams("")), { page: 1, noticeId: null });
  assert.deepEqual(readNoticeSearch(new URLSearchParams("page=3&notice=7")), { page: 3, noticeId: 7 });
  for (const value of ["0", "-1", "x", "1.5", ""]) assert.equal(readNoticeSearch(new URLSearchParams(`page=${value}`)).page, 1, value);
  for (const value of ["0", "abc", "01", ""]) assert.equal(readNoticeSearch(new URLSearchParams(`notice=${value}`)).noticeId, null, value);
  assert.equal(noticeSearch().toString(), "");
  assert.equal(noticeSearch({ page: 2, noticeId: 7 }).toString(), "page=2&notice=7");
});

test("#1065-S1 목록은 0부터 센 page로 읽고, 작성·수정 시각은 한국 시간으로 보이며, 등록은 제목과 내용만 보낸다", async () => {
  const { calls, api } = noticeHttp((method) => method === "GET"
    ? pageDto([noticeDto(), noticeDto({ noticeId: 6, title: "먼저 쓴 공지", updatedAt: "2026-12-09T15:30:00Z", updatedBy: 2, version: 1 })])
    : noticeDto({ noticeId: 8 }));
  const source = createHttpNoticeSource(api);
  const result = await source.list(1);
  assert.deepEqual(calls[0], ["GET", "/admin/notices?page=0"]);
  assert.equal(result.page, 1);
  assert.equal(result.pageCount, 1);
  assert.deepEqual(result.items.map(({ id, createdAt, updatedAt, createdBy, updatedBy }) => ({ id, createdAt, updatedAt, createdBy, updatedBy })), [
    { id: 7, createdAt: "2026.12.09 10:05", updatedAt: null, createdBy: "1", updatedBy: null },
    { id: 6, createdAt: "2026.12.09 10:05", updatedAt: "2026.12.10 00:30", createdBy: "1", updatedBy: "2" },
  ]);
  const created = await source.write({ title: "점검 안내", body: "첫 문단\n\n둘째 문단" });
  assert.deepEqual(calls[1], ["POST", "/admin/notices", { title: "점검 안내", body: "첫 문단\n\n둘째 문단" }]);
  assert.equal(created.id, 8);
});

test("#1065-S1 범위를 넘은 페이지는 마지막 페이지를 다시 읽고, 공지가 없으면 1페이지다", async () => {
  const { calls, api } = noticeHttp((_, path) => path.endsWith("page=4")
    ? pageDto([], { page: 4, totalPages: 2, totalElements: 21 })
    : path.endsWith("page=1") ? pageDto([noticeDto()], { page: 1, totalPages: 2, totalElements: 21 }) : pageDto([]));
  const source = createHttpNoticeSource(api);
  const result = await source.list(5);
  assert.deepEqual(calls.map(([, path]) => path), ["/admin/notices?page=4", "/admin/notices?page=1"]);
  assert.equal(result.page, 2);
  assert.deepEqual(await source.list(1), { page: 1, pageCount: 1, items: [] });
});

test("#1065-S2 고치기는 읽은 version과 함께 PUT하고, 지우기는 version을 쿼리로 DELETE한다", async () => {
  const { calls, api } = noticeHttp((method) => method === "PUT"
    ? noticeDto({ body: "고친 내용", updatedAt: "2026-12-09T02:00:00Z", updatedBy: 1, version: 1 }) : undefined);
  const source = createHttpNoticeSource(api);
  const saved = await source.edit(7, 0, { title: "점검 안내", body: "고친 내용" });
  assert.deepEqual(calls[0], ["PUT", "/admin/notices/7", { title: "점검 안내", body: "고친 내용", version: 0 }]);
  assert.equal(saved.version, 1);
  assert.equal(saved.updatedAt, "2026.12.09 11:00");
  await source.remove(7, 1);
  assert.deepEqual(calls[1], ["DELETE", "/admin/notices/7?version=1"]);
});

test("#1065-S3 입력은 서버처럼 앞뒤 공백을 뺀 코드 포인트로 세고, 길이·쓸 수 없는 문자를 칸마다 알린다", () => {
  assert.deepEqual(checkNoticeDraft({ title: "  점검  ", body: "\n첫 줄\n둘째 줄\n" }),
    { ok: true, draft: { title: "점검", body: "첫 줄\n둘째 줄" } });
  assert.deepEqual(checkNoticeDraft({ title: "   ", body: "내용" }),
    { ok: false, title: "제목은 1~100자로 입력해 주세요.", body: null });
  assert.equal(checkNoticeDraft({ title: "가".repeat(101), body: "내용" }).ok, false);
  assert.equal(checkNoticeDraft({ title: "가".repeat(100), body: "나".repeat(3000) }).ok, true);
  assert.equal(checkNoticeDraft({ title: "🐶".repeat(100), body: "내용" }).ok, true, "이모지 한 개는 한 글자다");
  assert.deepEqual(checkNoticeDraft({ title: "제목", body: "나".repeat(3001) }),
    { ok: false, title: null, body: "내용은 1~3,000자로 입력해 주세요." });
  assert.deepEqual(checkNoticeDraft({ title: "제목", body: "가\u0000나" }),
    { ok: false, title: null, body: "쓸 수 없는 문자가 있어요." });
  assert.deepEqual(checkNoticeDraft({ title: "가\uD800", body: "내용" }),
    { ok: false, title: "쓸 수 없는 문자가 있어요.", body: null });
  assert.equal(noticeLength("  🐶 가  "), 3);
  assert.equal(noticeErrorField("제목은 1~100자로 입력해 주세요."), "title");
  assert.equal(noticeErrorField("내용은 1~3,000자로 입력해 주세요."), "body");
  assert.equal(noticeErrorField("쓸 수 없는 문자가 있어요."), null);
});

test("#1065-S4 오류 상태는 화면 코드로 바꾸고 서버 문구를 남기며, 응답 모양이 다르면 INVALID_RESPONSE다", async () => {
  const statuses: Record<string, number> = { "1": 400, "2": 401, "3": 403, "4": 404, "5": 409, "6": 500 };
  const { api } = noticeHttp((_, path) => {
    const id = path.split("/").at(-1)!;
    return statuses[id] ? new ApiError(statuses[id], "ANY", `서버 문구 ${id}`) : noticeDto({ version: -1 });
  });
  const source = createHttpNoticeSource(api);
  for (const [id, code] of [["1", "VALIDATION"], ["2", "UNAUTHORIZED"], ["3", "FORBIDDEN"], ["4", "NOT_FOUND"], ["5", "CONFLICT"], ["6", "REQUEST_FAILED"]])
    assert.equal(await codeOf(source.get(Number(id))), code, id);
  await assert.rejects(source.get(5), (cause: unknown) => cause instanceof ApplicationError && cause.message === "서버 문구 5");
  assert.equal(await codeOf(source.get(9)), "INVALID_RESPONSE");
});

test("#1065-S4 데모 출처도 늦은 version의 고치기·지우기는 CONFLICT이고, 한 건 조회로 최신 version을 읽으면 지울 수 있으며 지운 뒤에는 NOT_FOUND다", async () => {
  const source = createPreviewNoticeSource();
  const [first] = (await source.list(1)).items;
  assert.equal(first.version, 0);
  await source.simulateOtherEdit!(first.id);
  assert.equal(await codeOf(source.edit(first.id, 0, { title: "Y가 고친 제목", body: "Y가 고친 내용" })), "CONFLICT");
  assert.equal(await codeOf(source.remove(first.id, 0)), "CONFLICT");
  const latest = await source.get(first.id);
  assert.equal(latest.version, 1);
  assert.notEqual(latest.updatedAt, null);
  await source.remove(first.id, latest.version);
  assert.equal(await codeOf(source.get(first.id)), "NOT_FOUND");
  assert.equal(await codeOf(source.edit(first.id, 1, { title: "제목", body: "내용" })), "NOT_FOUND");
});

test("#1065-S7 데모는 예시 공지를 최신 작성순으로 보이고, 등록한 공지가 맨 위에 오며 잘못된 입력은 저장하지 않는다", async () => {
  const source = createPreviewNoticeSource();
  const before = await source.list(1);
  assert.deepEqual(before.items.map(({ id }) => id), [...previewNotices].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).map(({ id }) => id));
  assert.equal(await codeOf(source.write({ title: " ", body: "내용" })), "VALIDATION");
  const created = await source.write({ title: " 점검 안내 ", body: "첫 문단\n\n둘째 문단" });
  assert.equal(created.title, "점검 안내");
  assert.equal(created.version, 0);
  const after = await source.list(1);
  assert.equal(after.items[0].id, created.id);
  assert.equal(after.items.length, before.items.length + 1);
  const edited = await source.edit(created.id, 0, { title: "점검 안내", body: "고친 내용" });
  assert.equal(edited.version, 1);
  assert.equal(edited.createdAt, created.createdAt);
  assert.equal((await createPreviewNoticeSource().list(1)).items.length, previewNotices.length, "새 출처는 처음 예시로 돌아간다");
});
