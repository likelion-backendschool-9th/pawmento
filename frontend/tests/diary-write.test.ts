import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient, ApiError } from "../lib/http/apiClient.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createDiaryWriteApi, diaryWriteFailure } from "../features/diary/api/diaryWriteApi.ts";
import { diaryActions, diaryDraftError, diaryTitleLength, diaryWriteRoute } from "../features/diary/utils/diaryWriteView.ts";
import type { DiaryReadEntry } from "../features/diary/types/DiaryRead.ts";

const draft = { title: "함께 걷던 날", content: "따뜻한 하루", recordedDate: "2026-12-01" };
const record: DiaryReadEntry = { ...draft, diaryId: "9007199254740993", petId: "9007199254740995", createdBy: "12", author: { memberId: "12", displayName: "가족 이름" }, version: 4, createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", attachments: [], location: null };

test("#413-S1 안전한 ID·version으로 쓰고 기존 첨부·위치·작성자 필드는 전송하지 않는다", async () => {
  const requests: { path: string; method: string; body: unknown }[] = [];
  const api = createDiaryWriteApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.credentials, "include");
    requests.push({ path: String(url), method: init!.method!, body: init?.body ? JSON.parse(String(init.body)) : null });
    return init?.method === "DELETE" ? new Response(null, { status: 204 }) : Response.json(record, { status: init?.method === "POST" ? 201 : 200 });
  } }));
  const input = { ...draft, attachmentIds: [], location: { mode: "NONE" }, createdBy: "999", displayName: "위조" };
  assert.equal((await api.create(record.petId, input)).diaryId, record.diaryId);
  assert.equal((await api.edit(record.petId, record.diaryId, 4, input)).version, 4);
  await api.delete(record.petId, record.diaryId, 4);
  assert.deepEqual(requests, [
    { path: `/api/v1/diaries?petId=${record.petId}`, method: "POST", body: draft },
    { path: `/api/v1/diaries/${record.diaryId}?petId=${record.petId}`, method: "PATCH", body: { ...draft, version: 4 } },
    { path: `/api/v1/diaries/${record.diaryId}?petId=${record.petId}&version=4`, method: "DELETE", body: null },
  ]);
  await assert.rejects(api.create("invalid", draft));
  await assert.rejects(api.edit(record.petId, record.diaryId, Number.MAX_SAFE_INTEGER + 1, draft));
  await assert.rejects(api.delete(record.petId, record.diaryId, -1));
  assert.equal(requests.length, 3, "잘못된 ID/버전으로 외부 쓰기 없음");
});

test("#413-S2 작성자 ID로 수정·삭제를 구분하고 소유주에게 타인 삭제만 제공한다", () => {
  assert.deepEqual(diaryActions("12", false, record), { edit: true, delete: true });
  assert.deepEqual(diaryActions("13", true, record), { edit: false, delete: true });
  assert.deepEqual(diaryActions("13", false, { ...record, author: { ...record.author, displayName: "13" } }), { edit: false, delete: false });
  assert.deepEqual(diaryWriteRoute("/pets/7/diary/new"), { petId: "7", diaryId: undefined });
  assert.deepEqual(diaryWriteRoute("/pets/7/diary/12/edit"), { petId: "7", diaryId: "12" });
  assert.equal(diaryWriteRoute("/pets/7/questions/12/edit"), null);
});

test("#413-S3 제목·본문·날짜 입력과 첨부가 있는 빈 본문 수정의 경계를 구분한다", () => {
  assert.equal(diaryDraftError(draft, "2026-12-01", false), "");
  for (const title of [" ", "a\nb", "a\u2028b", "🐾".repeat(101)]) assert(diaryDraftError({ ...draft, title }, "2026-12-01", false));
  assert.equal(diaryDraftError({ ...draft, title: "🐾".repeat(100) }, "2026-12-01", false), "");
  const spaced = " " + "🐾".repeat(100) + "　";
  assert.equal(diaryTitleLength(spaced), 100);
  assert.equal(diaryDraftError({ ...draft, title: spaced }, "2026-12-01", false), "");
  assert.equal(diaryTitleLength("\u00a0"), 1, "서버 strip은 NBSP를 제거하지 않음");
  assert(diaryDraftError({ ...draft, title: " " + "🐾".repeat(101) + " " }, "2026-12-01", false));
  assert(diaryDraftError({ ...draft, content: " " }, "2026-12-01", false));
  assert.equal(diaryDraftError({ ...draft, content: "" }, "2026-12-01", true), "");
  assert.equal(diaryDraftError({ ...draft, content: "가".repeat(3000) }, "2026-12-01", false), "");
  assert(diaryDraftError({ ...draft, content: "가".repeat(3001) }, "2026-12-01", false));
  for (const recordedDate of ["2026-02-29", "2026-12-02"]) assert(diaryDraftError({ ...draft, recordedDate }, "2026-12-01", false));
});

test("#413-S4 POST 502·504·응답 유실은 결과 불명확으로 분류하고 자동 재시도하지 않는다", async () => {
  for (const status of [502, 504]) {
    let writes = 0;
    const api = createDiaryWriteApi(createApiClient({ fetch: async () => { writes++; return Response.json({ code: "GATEWAY_ERROR" }, { status }); } }));
    await assert.rejects(api.create(record.petId, draft), cause => diaryWriteFailure(cause, "create") === "unknown");
    assert.equal(writes, 1);
  }
  assert.equal(diaryWriteFailure(new TypeError("network"), "create"), "unknown");
  assert.equal(diaryWriteFailure(new ApplicationError("INVALID_RESPONSE", "invalid"), "create"), "unknown");
  for (const [status, failure] of [[400, "invalid"], [401, "unauthorized"], [403, "forbidden"], [404, "missing"], [409, "conflict"]] as const) assert.equal(diaryWriteFailure(new ApiError(status, "ERROR", "error"), "create"), failure);
});

test("#938-S6 공유 확인값을 저장 요청에 연결하고 명단 변경 오류를 구분한다", async () => {
  const requests: { path: string; body: unknown }[] = [];
  const preview = { token: "preview-token", recipients: [{ memberId: 12, nickname: "가족", tag: "1234" }] };
  const api = createDiaryWriteApi(createApiClient({ fetch: async (url, init) => {
    const path = String(url);
    requests.push({ path, body: JSON.parse(String(init?.body)) });
    return path.includes("location-share-preview") ? Response.json(preview) : Response.json(record);
  } }));
  const confirmed = await api.sharePreview(record.petId);
  assert.deepEqual(confirmed, preview);
  const auto = { mode: "AUTO" } as const;
  const candidate = { sourceAssetId: "81", latitude: 37.5, longitude: 127, placeName: "공원" };
  await api.create(record.petId, draft, ["81"], auto, confirmed.token ?? undefined, candidate);
  await api.create(record.petId, draft, ["81"], auto, undefined, candidate);
  await api.edit(record.petId, record.diaryId, 4, draft, undefined, undefined, "");
  assert.deepEqual(requests.map(r => r.body), [
    {},
    { ...draft, attachmentIds: [81], location: auto, locationShareToken: preview.token,
      locationShareCandidate: { sourceAssetId: 81, latitude: 37.5, longitude: 127 } },
    { ...draft, attachmentIds: [81], location: auto },
    { ...draft, version: 4, locationShareToken: "" },
  ]);
  assert.equal(diaryWriteFailure(
    new ApiError(409, "DIARY_LOCATION_SHARE_CONFLICT", "가족이 바뀌었어요."), "create",
  ), "location-share-conflict");
});
