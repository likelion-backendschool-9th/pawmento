import { diaryLocationPresentation } from "../features/diary/utils/diaryLocationPresentation.ts";
import test from "node:test";
import assert from "node:assert/strict";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { createDiaryLocationApi, diaryLocationFailure } from "../features/diary/api/diaryLocationApi.ts";
import { createDiaryWriteApi } from "../features/diary/api/diaryWriteApi.ts";
import { createDiaryReadApi } from "../features/diary/api/diaryReadApi.ts";
import { matchesSubmission, type DiarySubmission } from "../features/diary/utils/submissionCheck.ts";
import type { DiaryReadEntry } from "../features/diary/types/DiaryRead.ts";
import type { DiaryLocationInput } from "../features/diary/types/DiaryLocation.ts";

const draft = { title: "함께한 길", content: "따뜻했던 오후", recordedDate: "2026-12-01" };
const none = { mode: "NONE" as const, latitude: null, longitude: null, placeName: null, sourceAssetId: null };
const manual = { mode: "MANUAL" as const, latitude: 0, longitude: -73.5, placeName: "공원", sourceAssetId: null };
const auto = { ...manual, mode: "AUTO" as const, sourceAssetId: "81" };
const entry: DiaryReadEntry = { ...draft, diaryId: "51", petId: "7", createdBy: "7", author: { memberId: "7", displayName: "가족" }, version: 4, createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", location: none, attachments: [{ assetId: "81", type: "IMAGE", available: true, mimeType: "image/png", sizeBytes: 12, width: 1, height: 1, durationMs: null, contentUrl: "/api/v1/diaries/51/attachments/81?petId=7", thumbnailUrl: null }] };

test("#1120-S1 서버의 계정 공유 정책과 저장 확인값을 읽고 위치 저장 및 AUTO 첨부 교체에 전달한다", async () => {
  const requests: { url: string; body?: Record<string, unknown> }[] = [];
  const api = createDiaryWriteApi(createApiClient({ fetch: async (input, init) => {
    const url = String(input);
    requests.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined });
    if (url.endsWith("/location-write-proof")) return Response.json({ accountBased: true });
    if (url.includes("/location-write-proof?")) {
      return Response.json({ accountBased: true, memberId: "7", token: "write-proof" });
    }
    return Response.json(entry);
  } }));
  assert.equal(await api.locationWritePolicy(), true);
  const proof = await api.locationWriteProof("7");
  assert.equal(proof.memberId, "7");
  const token = proof.token ?? undefined;
  await api.create("7", draft, ["81"], { mode: "AUTO" }, undefined, undefined, token);
  await api.edit("7", "51", 3, draft, ["81"], undefined, undefined, token);
  assert.deepEqual(requests, [
    { url: "/api/v1/diaries/location-write-proof", body: undefined },
    { url: "/api/v1/diaries/location-write-proof?petId=7", body: {} },
    { url: "/api/v1/diaries?petId=7", body: { ...draft, attachmentIds: [81], location: { mode: "AUTO" }, locationWriteProof: token } },
    { url: "/api/v1/diaries/51?petId=7", body: { ...draft, attachmentIds: [81], version: 3, locationWriteProof: token } },
  ]);
});

test("#444-S2 위치 생략·NONE·AUTO·MANUAL을 명시적 인자로만 직렬화하고 잘못된 위치는 전송하지 않는다", async () => {
  const bodies: Record<string, unknown>[] = [];
  const api = createDiaryWriteApi(createApiClient({ fetch: async (_url, init) => { bodies.push(JSON.parse(String(init?.body))); return Response.json(entry); } }));
  await api.create("7", draft, ["81"]);
  await api.edit("7", "51", 3, draft);
  await api.edit("7", "51", 3, draft, [], { mode: "NONE" });
  await api.create("7", draft, ["81"], { mode: "AUTO" });
  await api.edit("7", "51", 3, draft, undefined, { mode: "MANUAL", latitude: -0, longitude: -73.5, placeName: "　공원　" });
  assert(!("location" in bodies[0])); assert(!("location" in bodies[1]));
  assert.deepEqual(bodies[2], { ...draft, version: 3, attachmentIds: [], location: { mode: "NONE" } });
  assert.deepEqual(bodies[3].location, { mode: "AUTO" });
  assert.deepEqual(bodies[4], { ...draft, version: 3, location: { mode: "MANUAL", latitude: 0, longitude: -73.5, placeName: "공원" } });
  const invalid = [null, [], { mode: "KEEP" }, { mode: "AUTO", latitude: 0 }, { mode: "NONE", sourceAssetId: 81 }, { mode: "MANUAL", latitude: 91, longitude: 0 }, { mode: "MANUAL", latitude: 0, longitude: NaN }, { mode: "MANUAL", latitude: 0, longitude: 0, placeName: "가".repeat(256) }];
  for (const value of invalid) await assert.rejects(api.create("7", draft, ["81"], value as DiaryLocationInput), { code: "VALIDATION" });
  assert.equal(bodies.length, 5, "잘못된 위치로 외부 저장 요청 없음");
});

test("#444-S2 응답 유실 뒤 위치가 다르거나 유지/자동 후보가 불명확하면 저장 성공으로 안내하지 않는다", () => {
  const base: DiarySubmission = { petId: "7", accountId: "7", diaryId: "51", version: 3, draft, ids: ["81"], previousLocation: manual, attachmentsChanged: false };
  assert(matchesSubmission({ ...entry, location: manual }, base));
  assert(!matchesSubmission(entry, base), "생략한 MANUAL을 NONE으로 읽으면 불일치");
  assert(!matchesSubmission(entry, { ...base, previousLocation: null }), "가려진/알 수 없는 위치는 NONE으로 추측하지 않음");
  assert(matchesSubmission(entry, { ...base, location: { mode: "NONE" } }));
  assert(!matchesSubmission({ ...entry, location: null }, { ...base, location: { mode: "NONE" } }));
  assert(matchesSubmission({ ...entry, location: manual }, { ...base, location: { mode: "MANUAL", latitude: 0, longitude: -73.5, placeName: " 공원 " } }));
  assert(!matchesSubmission({ ...entry, location: manual }, { ...base, location: { mode: "MANUAL", latitude: 0, longitude: -73.5 } }), "서버가 보완한 이름은 확정하지 않음");
  const candidate = { sourceAssetId: "81", latitude: 0, longitude: -73.5, placeName: null };
  const explicitAuto = { ...base, location: { mode: "AUTO" as const } };
  assert(!matchesSubmission({ ...entry, location: auto }, explicitAuto), "후보 미확인과 후보 없음을 구분");
  assert(matchesSubmission({ ...entry, location: auto }, { ...explicitAuto, automaticCandidate: candidate }));
  assert(!matchesSubmission({ ...entry, location: { ...auto, latitude: 1 } }, { ...explicitAuto, automaticCandidate: candidate }));
  assert(matchesSubmission({ ...entry, location: { ...none, mode: "AUTO" } }, { ...explicitAuto, automaticCandidate: null }));
  assert(matchesSubmission({ ...entry, location: auto }, { ...base, previousLocation: auto }));
  assert(!matchesSubmission({ ...entry, location: { ...none, mode: "AUTO" } }, { ...base, previousLocation: auto }), "동시 철회로 달라진 AUTO는 확정하지 않음");
  assert(!matchesSubmission({ ...entry, location: auto }, { ...base, previousLocation: auto, attachmentsChanged: true }));
  assert(matchesSubmission({ ...entry, location: auto }, { ...base, previousLocation: auto, attachmentsChanged: true, automaticCandidate: candidate }));
  assert(!matchesSubmission({ ...entry, location: auto }, { ...base, diaryId: undefined }), "생성 생략은 NONE이며 AUTO가 아님");
});

test("#444-S3 후보의 쿠키·단일 petId·원래 version과 좌표/ID 검증을 지키며 정상 후보 없음과 실패를 구분한다", async () => {
  let dto: unknown = { sourceAssetId: 81, latitude: 0, longitude: -73.5 };
  const calls: { url: string; body: unknown }[] = [], controller = new AbortController();
  const api = createDiaryLocationApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.credentials, "include"); assert.equal(init?.signal, controller.signal);
    calls.push({ url: String(url), body: JSON.parse(String(init?.body)) }); return Response.json(dto);
  } }));
  assert.deepEqual(await api.candidate({ petId: "7", attachmentIds: ["81"] }, controller.signal), { sourceAssetId: "81", latitude: 0, longitude: -73.5, placeName: null });
  dto = { sourceAssetId: 81, latitude: -90, longitude: 180 };
  assert.deepEqual(await api.candidate({ petId: "7", attachmentIds: ["81"] }, controller.signal), { sourceAssetId: "81", latitude: -90, longitude: 180, placeName: null });
  dto = { sourceAssetId: null, latitude: null, longitude: null };
  assert.equal(await api.candidate({ petId: "7", attachmentIds: [], diaryId: "51", version: 0 }, controller.signal), null);
  assert.deepEqual(calls, [{ url: "/api/v1/diaries/location-candidates?petId=7", body: { attachmentIds: [81] } }, { url: "/api/v1/diaries/location-candidates?petId=7", body: { attachmentIds: [81] } }, { url: "/api/v1/diaries/location-candidates?petId=7", body: { attachmentIds: [], diaryId: 51, version: 0 } }]);
  for (const query of [{ diaryId: "51" }, { version: 0 }, { diaryId: "51", version: -1 }, { diaryId: "9007199254740993", version: 0 }]) await assert.rejects(api.candidate({ petId: "7", attachmentIds: ["81"], ...query }, controller.signal), { code: "VALIDATION" });
  for (const attachmentIds of [[, "81"] as string[], ["81", ,] as string[], new Array<string>(1), ["81", "81"], [81, "81"] as unknown as string[], ["9007199254740993"], ["1", "2", "3", "4", "5", "6"]]) await assert.rejects(api.candidate({ petId: "7", attachmentIds }, controller.signal), { code: "VALIDATION" });
  assert.equal(calls.length, 3, "잘못된 편집/첨부로 후보 조회 요청 없음");
  for (const invalid of [null, {}, { sourceAssetId: 81, latitude: null, longitude: null }, { sourceAssetId: 82, latitude: 0, longitude: 0 }, { sourceAssetId: 81, latitude: 91, longitude: 0 }, { sourceAssetId: 81, latitude: 0, longitude: "0" }, { sourceAssetId: Number.MAX_SAFE_INTEGER + 1, latitude: 0, longitude: 0 }]) {
    dto = invalid; await assert.rejects(api.candidate({ petId: "7", attachmentIds: ["81"] }, controller.signal), { code: "INVALID_RESPONSE" });
  }
  dto = { ...entry, location: { ...auto, sourceAssetId: null, consentRevision: 123 } };
  const read = createDiaryReadApi(createApiClient({ fetch: async () => Response.json(dto) }));
  assert.deepEqual((await read.get("7", "51")).location, { ...auto, sourceAssetId: null }, "가족 좌표와 null 대표 자산 보존, 내부 필드 제외");
  for (const location of [{ ...manual, latitude: null }, { ...none, longitude: 0 }, { ...auto, mode: ["AUTO"] }]) {
    dto = { ...entry, location }; await assert.rejects(read.get("7", "51"), { code: "INVALID_RESPONSE" });
  }
});

test("#444-S4 철회는 본문 없는 POST·쿠키·중단 신호를 사용하고 오류를 재시도/성공으로 바꾸지 않는다", async () => {
  const controller = new AbortController(); let calls = 0;
  const http = createApiClient({ fetch: async (url, init) => {
    calls++; assert.equal(init?.credentials, "include"); assert.equal(init?.method, "POST");
    if (String(url).includes("location-consents")) {
      assert.equal(String(url), "/api/v1/diaries/location-consents/81/revoke?petId=7");
      assert.equal(init?.body, undefined); assert.equal(new Headers(init?.headers).has("Content-Type"), false); assert.equal(init?.signal, controller.signal);
    } else assert.equal(init?.body, "{}", "기존 logout POST 동작 유지");
    return new Response(null, { status: 204 });
  } });
  const api = createDiaryLocationApi(http);
  await api.revoke("7", "81", controller.signal); await http.postEmpty("/auth/logout");
  assert.equal(calls, 2);
  await assert.rejects(api.candidate({ petId: "bad", attachmentIds: [] }));
  await assert.rejects(api.revoke("7", "bad"), { code: "VALIDATION" }); assert.equal(calls, 2);
  for (const status of [400, 401, 403, 404, 409, 503]) {
    let requests = 0;
    const bad = createDiaryLocationApi(createApiClient({ fetch: async () => { requests++; return Response.json({ code: "ERROR" }, { status }); } }));
    await assert.rejects(bad.revoke("7", "81"), error => error instanceof ApiError && error.status === status);
    await assert.rejects(bad.candidate({ petId: "7", attachmentIds: [] }), error => error instanceof ApiError && error.status === status);
    assert.equal(requests, 2, "실패를 자동 재시도하지 않음");
  }
  for (const status of [200, 201, 202, 205, 206]) {
    let requests = 0;
    const uncertain = createDiaryLocationApi(createApiClient({ fetch: async () => {
      requests++;
      return new Response(status === 205 ? null : "<html>처리 중</html>", { status, headers: { "Content-Type": "text/html" } });
    } }));
    await assert.rejects(uncertain.revoke("7", "81"), error => error instanceof ApplicationError && error.code === "INVALID_RESPONSE" && diaryLocationFailure(error) === "unknown");
    assert.equal(requests, 1, `미확인 ${status}를 자동 재시도하지 않음`);
  }
  // 성공 상태를 따로 지정하지 않은 기존 소비자는 이전의 2xx 동작을 유지한다.
  await createApiClient({ fetch: async () => new Response("ok", { status: 200 }) }).postEmpty("/auth/logout");
  assert.equal(diaryLocationFailure(new ApiError(403, "ERROR", "error")), "forbidden");
  assert.equal(diaryLocationFailure(new TypeError("network")), "unknown");
});


test("#444-S3 첨부 교체 후 후보 확인 전 이전 AUTO 위치를 지도 초기값에 재사용하지 않는다", () => {
  assert.equal(diaryLocationPresentation(auto, undefined, undefined, true), null);
  assert.equal(diaryLocationPresentation(auto, undefined, null, true), null);
  assert.equal(diaryLocationPresentation(auto, { mode: "AUTO" }, undefined, false), null);
  assert.equal(diaryLocationPresentation(auto, undefined, undefined, false)?.placeName, auto.placeName);
  const changed = { sourceAssetId: "82", latitude: 37.5, longitude: 127, placeName: null };
  assert.deepEqual(diaryLocationPresentation(auto, undefined, changed, true), { latitude: 37.5, longitude: 127, placeName: null });
  assert.equal(diaryLocationPresentation(auto, undefined, { sourceAssetId: auto.sourceAssetId, latitude: auto.latitude, longitude: auto.longitude, placeName: null }, true)?.placeName, auto.placeName);
  assert.deepEqual(diaryLocationPresentation(auto, { mode: "MANUAL", latitude: 36, longitude: 128, placeName: "새 장소" }, undefined, true), { latitude: 36, longitude: 128, placeName: "새 장소" });
});
