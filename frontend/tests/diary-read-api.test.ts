import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient, ApiError } from "../lib/http/apiClient.ts";
import { createDiaryReadApi } from "../features/diary/api/diaryReadApi.ts";

const entry = () => ({
  diaryId: 51, petId: 7, createdBy: 12,
  author: { memberId: 12, displayName: "작성 당시 가족 이름" },
  title: null, content: "함께 걸었어요.", recordedDate: "2026-11-20",
  createdAt: "2026-11-21T01:00:00Z", updatedAt: "2026-11-21T01:00:00Z", version: 3,
  attachments: [
    { assetId: 81, type: "AUDIO", mimeType: "audio/mp4", sizeBytes: 1024, durationMs: 12000, width: null, height: null, available: true, contentUrl: "/api/v1/diaries/51/attachments/81?petId=7", thumbnailUrl: null },
    { assetId: 82, type: "IMAGE", mimeType: "image/jpeg", sizeBytes: 2048, durationMs: null, width: 200, height: 100, available: true, contentUrl: "/api/v1/diaries/51/attachments/82?petId=7", thumbnailUrl: "/api/v1/diaries/51/attachments/82/thumbnail?petId=7" },
    { assetId: 83, type: "IMAGE", mimeType: "image/png", sizeBytes: 50, durationMs: null, width: 20, height: 20, available: false, contentUrl: null, thumbnailUrl: null },
  ], location: null,
});
const page = (items: ReturnType<typeof entry>[]) => ({ items, page: 0, size: 9, totalElements: items.length, totalPages: items.length ? 1 : 0 });

test("#366-S2 서버 작성자·무제목·비공개 위치·첨부 상태를 목록/직접 상세에 보존한다", async () => {
  const api = createDiaryReadApi(createApiClient({ fetch: async (url) => Response.json(String(url).includes("/diaries/51?") ? entry() : page([entry()])) }));
  const list = await api.list({ petId: "7" });
  const detail = await api.get("7", "51");
  assert.deepEqual(list.items[0], detail);
  assert.equal(detail.diaryId, "51");
  assert.equal(detail.author.displayName, "작성 당시 가족 이름");
  assert.equal(detail.createdBy, "12");
  assert.equal(detail.author.memberId, "12");
  assert.equal(detail.title, null);
  assert.equal(detail.recordedDate, "2026-11-20");
  assert.equal(detail.content, "함께 걸었어요.");
  assert.equal(detail.version, 3);
  assert.equal(detail.location, null);
  assert.deepEqual(detail.attachments.map(f => [f.assetId, f.type]), [["81", "AUDIO"], ["82", "IMAGE"], ["83", "IMAGE"]]);
  assert.equal(detail.attachments[0].contentUrl, "/api/v1/diaries/51/attachments/81?petId=7");
  assert.equal(detail.attachments[1].thumbnailUrl, "/api/v1/diaries/51/attachments/82/thumbnail?petId=7");
  assert.equal(detail.attachments[2].contentUrl, null);
  assert.equal(detail.attachments[2].available, false);
});

test("#366-S3 목록 페이지/날짜와 월 집계는 쿠키 포함 단일 조회를 사용하고 빈 결과를 유지한다", async () => {
  const calls: string[] = [];
  const api = createDiaryReadApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.method, "GET");
    assert.equal(init?.credentials, "include");
    calls.push(String(url));
    const u = new URL(String(url), "https://local.test");
    if (u.pathname.endsWith("/calendar")) return Response.json({ petId: 7, month: "2026-02", days: [{ date: "2026-02-28", count: 2 }] });
    return Response.json({ ...page([]), page: Number(u.searchParams.get("page")) });
  } }));
  assert.deepEqual(await api.list({ petId: "7" }), page([]));
  await api.list({ petId: "7", date: "2026-02-28", page: 1 });
  assert.deepEqual(await api.calendar("7", "2026-02"), { petId: "7", month: "2026-02", days: [{ date: "2026-02-28", count: 2 }] });
  assert.deepEqual(calls, ["/api/v1/diaries?petId=7&page=0&size=9", "/api/v1/diaries?petId=7&page=1&size=9&date=2026-02-28", "/api/v1/diaries/calendar?petId=7&month=2026-02"]);
  for (const date of ["", "2026-02-29", "0000-01-01"]) await assert.rejects(api.list({ petId: "7", date }));
  await assert.rejects(api.list({ petId: "7", size: 101 }));
  await assert.rejects(api.calendar("7", "2026-13"));
  assert.equal(calls.length, 3, "잘못된 조회 입력으로 외부 요청하지 않음");
});

test("#366-S2 잘못된 부모·안전하지 않은 숫자 ID는 거부하고 문자열 ID와 허용된 위치는 보존한다", async () => {
  let dto: unknown = entry();
  const api = createDiaryReadApi(createApiClient({ fetch: async () => Response.json(dto) }));
  for (const invalid of [{ ...entry(), petId: 8 }, { ...entry(), diaryId: 52 }, { ...entry(), createdBy: Number.MAX_SAFE_INTEGER + 1 }]) {
    dto = invalid;
    await assert.rejects(api.get("7", "51"), { code: "INVALID_RESPONSE" });
  }
  dto = { ...entry(), diaryId: "9007199254740993", location: { mode: "AUTO", latitude: 0, longitude: -73.5, placeName: null, sourceAssetId: 82 } };
  const result = await api.get("7", "9007199254740993");
  assert.equal(result.diaryId, "9007199254740993");
  assert.deepEqual(result.location, { mode: "AUTO", latitude: 0, longitude: -73.5, placeName: null, sourceAssetId: "82" });
});

test("#366-S3 서버 오류는 빈 목록/데모로 바꾸지 않고 원래 HTTP 오류로 전달한다", async () => {
  for (const status of [401, 403, 404, 503]) {
    const api = createDiaryReadApi(createApiClient({ fetch: async () => Response.json({ code: "DENIED", message: "원래 오류" }, { status }) }));
    for (const request of [() => api.list({ petId: "7" }), () => api.get("7", "51"), () => api.calendar("7", "2026-11")])
      await assert.rejects(request(), e => e instanceof ApiError && e.status === status && e.message === "원래 오류");
  }
});
