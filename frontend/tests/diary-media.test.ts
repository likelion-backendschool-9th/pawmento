import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createApiClient, ApiError } from "../lib/http/apiClient.ts";
import { createMediaUploadApi, mediaFailure } from "../features/media/api/mediaUploadApi.ts";
import { createDiaryWriteApi, diaryWriteFailure } from "../features/diary/api/diaryWriteApi.ts";
import { inspectPhoto, FILE_BYTES } from "../features/media/utils/photoInput.ts";
import { canRetryAttachmentConflict } from "../features/diary/utils/diaryWriteView.ts";
import { prepareVoice } from "../features/media/utils/voiceInput.ts";
import { hasSubmissionContent, matchesSubmission } from "../features/diary/utils/submissionCheck.ts";
import type { DiaryReadEntry } from "../features/diary/types/DiaryRead.ts";

const media = (status = "PENDING") => ({ assetId: 81, petId: 7, purpose: "DIARY_ATTACHMENT", type: "IMAGE", status, expiresAt: "2000-01-01T00:00:00Z", failureReason: null, mimeType: status === "READY" ? "image/png" : null, sizeBytes: status === "READY" ? 12 : null, durationMs: null, contentPath: "/api/v1/media/81/content?petId=7", statusPath: "/api/v1/media/81?petId=7", previewPath: status === "READY" ? "/api/v1/media/81/preview?petId=7" : null, thumbnailPath: null });
const draft = { title: "같은 제목", content: "본문", recordedDate: "2026-12-01" };
const entry: DiaryReadEntry = { ...draft, diaryId: "51", petId: "7", createdBy: "7", author: { memberId: "7", displayName: "이름" }, version: 4, createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", location: { mode: "NONE", latitude: null, longitude: null, placeName: null, sourceAssetId: null }, attachments: [{ assetId: "81", type: "IMAGE", available: false, mimeType: "image/png", sizeBytes: 1, durationMs: null, width: 1, height: 1, contentUrl: null, thumbnailUrl: null }] };

test("#423-S1 JSON·단일 multipart·쿠키 계약을 유지하고 READY에 발급 만료를 적용하지 않는다", async () => {
  for (const status of [413, 415]) assert.equal(mediaFailure(new ApiError(status, "ERROR", "error")).uncertain, false);
  const calls: string[] = [];
  const http = createApiClient({ fetch: async (url, init) => {
    calls.push(String(url)); assert.equal(init?.credentials, "include");
    const headers = new Headers(init?.headers);
    if (init?.body instanceof FormData) {
      assert.equal(headers.has("Content-Type"), false);
      assert.equal(headers.get("X-Pawmento-Upload"), "1", "multipart 업로드 보안 필터의 필수 헤더");
      assert.deepEqual([...init.body.keys()], ["file"]);
      assert.equal((init.body.get("file") as File).name, "photo.png");
      return Response.json(media("PROCESSING"), { status: 202 });
    }
    if (init?.method === "POST") {
      assert.equal(headers.get("Content-Type"), "application/json");
      assert.deepEqual(JSON.parse(String(init.body)), { purpose: "DIARY_ATTACHMENT", filename: "photo.png", mimeType: "image/png", sizeBytes: 3, locationConsent: { granted: false } });
      return Response.json(media(), { status: 201 });
    }
    return init?.method === "DELETE" ? new Response(null, { status: 202 }) : Response.json(media("READY"));
  } });
  const api = createMediaUploadApi(http), file = new File(["png"], "photo.png", { type: "image/png" });
  assert.equal((await api.create("7", file)).status, "PENDING");
  assert.equal((await api.upload("7", "81", file)).status, "PROCESSING");
  assert.equal((await api.get("7", "81")).status, "READY");
  await api.cancel("7", "81");
  assert.equal(calls.length, 4);
  const bad = createMediaUploadApi(createApiClient({ fetch: async () => Response.json({ ...media("READY"), previewPath: "https://untrusted.test/photo" }) }));
  await assert.rejects(bad.get("7", "81"));
});

test("#423-S2 원본 컨테이너·단일 프레임·픽셀 수를 검사하고 지원 불가 원본을 거부한다", () => {
  const load = (name: string) => Uint8Array.from(readFileSync(`../backend/src/test/resources/media/${name}`)).buffer;
  for (const [name, mime] of [["sample.jpg", "image/jpeg"], ["oriented.jpg", "image/jpeg"], ["sample.png", "image/png"], ["sample.webp", "image/webp"]]) assert.equal(inspectPhoto(load(name)).mime, mime);
  assert.throws(() => inspectPhoto(load("too-many-pixels.png")));
  assert.throws(() => inspectPhoto(new TextEncoder().encode('<svg xmlns="http://www.w3.org/2000/svg"/>').buffer));
  const trailing = new Uint8Array(load("sample.png").byteLength + 1); trailing.set(new Uint8Array(load("sample.png"))); assert.throws(() => inspectPhoto(trailing.buffer));
  assert.throws(() => inspectPhoto(new ArrayBuffer(FILE_BYTES + 1)));
  const jpeg = new Uint8Array(load("sample.jpg"));
  const mpf = new Uint8Array(jpeg.length + 8);
  mpf.set(jpeg.subarray(0, 2)); mpf.set([255, 226, 0, 6, 77, 80, 70, 0], 2); mpf.set(jpeg.subarray(2), 10);
  assert.throws(() => inspectPhoto(mpf.buffer), /여러 이미지/);
  assert.throws(() => inspectPhoto(jpeg.slice(0, -2).buffer), /파일의 구조/);
  assert.throws(() => inspectPhoto(new TextEncoder().encode("unsupported image format").buffer), /HEIC·GIF/);
});

test("#423-S4 첨부 미변경 생략·변경 전체 목록·명시적 전체 제거를 구분한다", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createDiaryWriteApi(createApiClient({ fetch: async (_url, init) => { bodies.push(JSON.parse(String(init?.body))); return Response.json(entry); } }));
  await api.edit("7", "51", 3, draft);
  await api.edit("7", "51", 3, draft, ["81", "82"]);
  await api.edit("7", "51", 3, draft, []);
  assert.equal("attachmentIds" in bodies[0], false); assert.deepEqual(bodies[1].attachmentIds, [81, 82]); assert.deepEqual(bodies[2].attachmentIds, []);
  for (const b of bodies) assert.equal("location" in b, false);
  await assert.rejects(api.edit("7", "51", 3, draft, ["9007199254740993"]));
  await assert.rejects(api.edit("7", "51", 3, draft, ["81", "81"]));
  for (const attachmentIds of [[, "81"] as string[], ["81", ,] as string[], new Array<string>(1)]) {
    await assert.rejects(api.create("7", draft, attachmentIds), { code: "VALIDATION" });
    await assert.rejects(api.edit("7", "51", 3, draft, attachmentIds), { code: "VALIDATION" });
  }
  assert.equal(bodies.length, 3, "불명확/중복 ID·빈 칸으로 외부 저장하지 않음");
  assert.equal(canRetryAttachmentConflict(entry, entry, "7"), true);
  assert.equal(canRetryAttachmentConflict(entry, { ...entry, version: 5 }, "7"), false);
  assert.equal(canRetryAttachmentConflict(entry, { ...entry, diaryId: "52" }, "7"), false);
  assert.equal(canRetryAttachmentConflict(entry, entry, "8"), false);
});

test("#423-S5 POST/PATCH 응답 유실은 불명확이며 상세 ID 없는 생성도 목록 후보를 검증한다", () => {
  for (const operation of ["create", "edit"] as const) for (const cause of [new ApiError(502, "ERROR", "error"), new ApiError(504, "ERROR", "error"), new TypeError("network")]) assert.equal(diaryWriteFailure(cause, operation), "unknown");
  const snapshot = { petId: "7", accountId: "7", draft, ids: ["81"], previousLocation: entry.location, attachmentsChanged: false };
  assert.equal(matchesSubmission(entry, snapshot), true);
  assert.equal(matchesSubmission(entry, { ...snapshot, knownDiaryIds: [entry.diaryId] }), false, "제출 전 확인한 기존 후보 제외");
  const textOnly = { ...entry, attachments: [] };
  assert.equal(hasSubmissionContent(textOnly, { ...snapshot, ids: [] }), true);
  assert.equal(matchesSubmission(textOnly, { ...snapshot, ids: [] }), false, "같은 본문만으로 POST 결과를 확정하지 않음");
  assert.equal(matchesSubmission(textOnly, { ...snapshot, ids: [], diaryId: entry.diaryId, version: 3 }), true, "PATCH는 알려진 ID와 version 증가로 구분");
  assert.equal(matchesSubmission({ ...entry, createdBy: "8" }, snapshot), false);
  assert.equal(matchesSubmission({ ...entry, attachments: [] }, snapshot), false, "같은 제목만으로 성공 확정하지 않음");
  assert.equal(matchesSubmission(entry, { ...snapshot, diaryId: "51", version: 4 }), false, "이전 version은 반영 증거가 아님");
});


test("#423-S1 음성 파일은 실제 컨테이너로 MIME 별칭을 확인하고 확장자 위장을 거부한다", async () => {
  const bytes = readFileSync("../backend/src/test/resources/media/sample.m4a");
  const file = await prepareVoice(new File([bytes], "voice.m4a", { type: "audio/x-m4a" }));
  assert.equal(file.type, "audio/mp4"); assert.equal(file.size, bytes.length);
  await assert.rejects(prepareVoice(new File(["not audio"], "voice.mp3", { type: "audio/mpeg" })));
});
