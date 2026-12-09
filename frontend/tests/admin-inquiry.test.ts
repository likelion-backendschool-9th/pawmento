import assert from "node:assert/strict";
import test from "node:test";
import { createHttpInquirySource } from "../features/admin/api/adminInquirySource.ts";
import { createPreviewInquirySource, previewInquiries } from "../features/admin/utils/inquiryPreviewData.ts";
import {
  answerLength, inquirySearch, normalizeAnswerInput, parseInquiryId, parseInquiryPage, readInquirySearch,
  revocationAnswerTemplate, revocationStatusLabel, withdrawalDeadline,
} from "../features/admin/utils/inquiryListState.ts";
import {
  processRevocationAndReload, REVOCATION_STATUS_UNKNOWN, revocationJobView,
} from "../features/admin/utils/inquiryRevocationProcess.ts";
import { createAdminInquiryApi } from "../features/inquiry/api/adminInquiryApi.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const member = { memberId: 101, nickname: "보리보호자", tag: "0002", withdrawn: false };
const itemDto = (overrides: Record<string, unknown> = {}) => ({
  inquiryId: 4, category: "BUG", title: "산책 기록이 저장되지 않아요", member, createdAt: "2026-12-04T09:10:00Z",
  status: "WAITING", answeredAt: null, ...overrides,
});
const detailDto = (overrides: Record<string, unknown> = {}) => ({
  ...itemDto(), content: "산책을 끝냈는데 기록이 없어요", answer: null, answeredBy: null, version: 0, ...overrides,
});

function inquiryHttp(respond: (method: string, path: string, body?: unknown) => unknown) {
  const calls: unknown[][] = [];
  const call = async (method: string, path: string, body?: unknown) => {
    calls.push(body === undefined ? [method, path] : [method, path, body]);
    const result = respond(method, path, body);
    if (result instanceof Error) throw result;
    return result;
  };
  const http = {
    get: (path: string) => call("GET", path),
    put: (path: string, body?: unknown) => call("PUT", path, body),
    post: (path: string, body?: unknown) => call("POST", path, body),
  } as unknown as ApiClient;
  return { calls, api: createAdminInquiryApi(http) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return cause instanceof ApplicationError ? cause.code : "unknown";
  }
  assert.fail("요청이 실패해야 한다");
};

test("#956-S2 주소가 없으면 답변 대기 1쪽이고, 모르는 상태는 전체, 잘못된 쪽은 1쪽이며 기본값은 주소에서 뺀다", () => {
  assert.deepEqual(readInquirySearch(new URLSearchParams("")), { status: "WAITING", page: 1 });
  assert.deepEqual(readInquirySearch(new URLSearchParams("status=ANSWERED&page=3")), { status: "ANSWERED", page: 3 });
  assert.deepEqual(readInquirySearch(new URLSearchParams("status=DONE&page=x")), { status: "ALL", page: 1 });
  assert.deepEqual(readInquirySearch(new URLSearchParams("status=waiting")), { status: "ALL", page: 1 });
  for (const value of ["0", "-1", "1.5", "107374184", "9999999999", ""]) assert.equal(parseInquiryPage(value), 1, value);
  assert.equal(parseInquiryPage("107374183"), 107374183, "API의 마지막 page 107374182는 화면 쪽 107374183이다");
  assert.equal(inquirySearch().toString(), "");
  assert.equal(inquirySearch({ status: "ALL", page: 2, inquiryId: 4 }).toString(), "status=ALL&page=2&inquiry=4");
  assert.equal(parseInquiryId("4"), 4);
  for (const value of ["0", "abc", "01", "", null]) assert.equal(parseInquiryId(value), null, String(value));
});

test("#956-S2 목록은 상태와 0부터 센 page로 읽고, 화면 행에는 유형 이름·닉네임#태그·한국 시간이 보이며 탈퇴 회원은 탈퇴한 회원이다", async () => {
  const { calls, api } = inquiryHttp((_, path) => path.includes("page=0") ? {
    items: [itemDto(), itemDto({ inquiryId: 6, category: "SERVICE", member: { memberId: 103, nickname: null, tag: null, withdrawn: true } })],
    page: 0, size: 20, totalElements: 2, totalPages: 1,
  } : { items: [], page: 4, size: 20, totalElements: 2, totalPages: 1 });
  const source = createHttpInquirySource(api);
  const result = await source.list("WAITING", 1);
  assert.deepEqual(calls, [["GET", "/admin/inquiries?status=WAITING&page=0"]]);
  assert.deepEqual(result.items[0], {
    id: 4, category: "오류 제보", title: "산책 기록이 저장되지 않아요", memberId: "101", memberName: "보리보호자#0002",
    memberWithdrawn: false, createdAt: "2026.12.04 18:10", status: "WAITING", answeredAt: null, deadline: null, overdue: false,
  });
  assert.equal(result.items[1].memberName, "탈퇴한 회원");
  assert.equal(result.items[1].memberWithdrawn, true);

  // 전체는 status 없이 읽고, 범위를 넘은 쪽이면 마지막 쪽을 다시 읽는다
  calls.length = 0;
  const last = await source.list("ALL", 5);
  assert.deepEqual(calls, [["GET", "/admin/inquiries?page=4"], ["GET", "/admin/inquiries?page=0"]]);
  assert.equal(last.page, 1);
});

test("#956-S2 답변은 상세에서 읽은 version과 함께 보내고, 저장 결과의 답변 완료·답변 시각·답변한 관리자를 받는다", async () => {
  const { calls, api } = inquiryHttp((method) => method === "PUT"
    ? detailDto({ status: "ANSWERED", answer: "확인해 보니 고쳐졌어요.", answeredBy: 1, answeredAt: "2026-12-08T06:30:00Z", version: 1 })
    : detailDto());
  const source = createHttpInquirySource(api);
  const detail = await source.get(4);
  assert.equal(detail.version, 0);
  assert.equal(detail.content, "산책을 끝냈는데 기록이 없어요");
  const saved = await source.answer(4, detail.version, "확인해 보니 고쳐졌어요.");
  assert.deepEqual(calls, [["GET", "/admin/inquiries/4"],
    ["PUT", "/admin/inquiries/4/answer", { answer: "확인해 보니 고쳐졌어요.", version: 0 }]]);
  assert.equal(saved.status, "ANSWERED");
  assert.equal(saved.answeredAt, "2026.12.08 15:30");
  assert.equal(saved.answeredBy, "1");
  assert.equal(saved.version, 1);
});

test("#956-S2 답변 입력은 서버처럼 앞뒤 공백을 빼고 코드 포인트로 1~2,000자이며 NUL은 받지 않는다", () => {
  assert.equal(normalizeAnswerInput("  고쳤어요  "), "고쳤어요");
  assert.equal(normalizeAnswerInput(" \n "), null);
  assert.equal(normalizeAnswerInput("😀".repeat(2000)), "😀".repeat(2000));
  assert.equal(normalizeAnswerInput("가".repeat(2001)), null);
  assert.equal(normalizeAnswerInput("답\u0000"), null);
  assert.equal(answerLength(" 😀가 "), 2);
});

test("#956-S5 오류 상태는 화면 코드로 바꾸고, 응답 모양이 다르면 INVALID_RESPONSE다", async () => {
  for (const [status, code] of [[400, "VALIDATION"], [401, "UNAUTHORIZED"], [403, "FORBIDDEN"], [404, "NOT_FOUND"],
    [409, "CONFLICT"], [500, "REQUEST_FAILED"]] as const) {
    const { api } = inquiryHttp(() => new ApiError(status, "X", "실패"));
    assert.equal(await codeOf(api.answer(4, 0, "답")), code, String(status));
  }
  for (const bad of [detailDto({ version: "0" }), detailDto({ status: "DONE" }), detailDto({ member: { ...member, nickname: null } }),
    detailDto({ inquiryId: 0 }), detailDto({ createdAt: "어제" }), null]) {
    const { api } = inquiryHttp(() => bad);
    assert.equal(await codeOf(api.get(4)), "INVALID_RESPONSE", JSON.stringify(bad));
  }
});

test("#956-S5 데모 출처도 같은 version으로 늦게 저장하면 CONFLICT이고, 최신을 읽은 뒤 다시 저장하면 성공한다", async () => {
  const source = createPreviewInquirySource();
  const waiting = await source.list("WAITING", 1);
  assert.deepEqual(waiting.items.map((item) => item.id), [1, 4, 5, 6, 7], "답변 대기는 먼저 온 순서다");
  assert.equal(waiting.items[3].memberName, "탈퇴한 회원");
  assert.deepEqual((await source.list("ALL", 1)).items.map((item) => item.id), [7, 6, 5, 4, 3, 2, 1], "전체는 최신순이다");

  const read = await source.get(4);
  await source.simulateOtherAnswer!(4);
  assert.equal(await codeOf(source.answer(4, read.version, "늦은 답변")), "CONFLICT");
  const latest = await source.get(4);
  assert.equal(latest.answer, "다른 관리자가 먼저 남긴 예시 답변이에요.");
  const saved = await source.answer(4, latest.version, "  최신을 보고 고친 답변  ");
  assert.equal(saved.answer, "최신을 보고 고친 답변");
  assert.equal(saved.version, latest.version + 1);
  assert.deepEqual((await source.list("WAITING", 1)).items.map((item) => item.id), [1, 5, 6, 7], "답한 문의는 대기 목록에서 빠진다");
  assert.equal(await codeOf(source.answer(2, 1, "종료된 문의")), "INQUIRY_CLOSED", "종료된 문의에는 답하지 않는다");
  assert.equal(await codeOf(source.answer(99, 0, "답")), "NOT_FOUND");
  assert.equal(await codeOf(source.answer(5, 0, "  ")), "VALIDATION");
  assert.equal(previewInquiries.find((item) => item.id === 4)?.answer, null, "예시 원본은 바뀌지 않는다");
});

const withdrawalDto = (revocation: Record<string, unknown> = {}, overrides: Record<string, unknown> = {}) => detailDto({
  inquiryId: 7, category: "LOCATION_WITHDRAWAL", title: "위치정보 동의 철회 요청", content: "",
  locationRevocation: { eraseStoredLocations: true, outcome: null, processedAt: null, processedBy: null, revocationId: null,
    revocationStatus: null, ...revocation },
  ...overrides,
});
const processedDto = (overrides: Record<string, unknown> = {}) => ({
  inquiryId: 7, outcome: "ACCEPTED", processedAt: "2026-12-08T06:30:00Z", processedBy: 1, revocationId: 55,
  revocationStatus: "PROCESSING", status: "WAITING", version: 1, ...overrides,
});

test("#956-S9 위치 철회 상세는 저장 위치 삭제 요청과 처리 결과를 읽고, 철회 처리는 본문 없이 POST해 결과와 새 version을 받는다", async () => {
  const { calls, api } = inquiryHttp((method) => method === "POST" ? processedDto() : withdrawalDto());
  const source = createHttpInquirySource(api);
  const before = await source.get(7);
  assert.deepEqual(before.locationRevocation, { eraseStoredLocations: true, outcome: null, processedAt: null, processedBy: null,
    revocationId: null, revocationStatus: null });
  assert.equal(before.deadline, "2026.12.14", "보낸 날(한국 시간 12.04) + 10일");
  const processed = await source.processRevocation(7);
  assert.deepEqual(calls, [["GET", "/admin/inquiries/7"], ["POST", "/admin/inquiries/7/location-revocation"]]);
  assert.deepEqual(processed, { outcome: "ACCEPTED", processedAt: "2026.12.08 15:30", processedBy: "1", revocationId: "55",
    revocationStatus: "PROCESSING", status: "WAITING", version: 1 });

  // 처리한 뒤의 상세. 동의만 철회면 작업 ID·상태가 없다
  const { api: after } = inquiryHttp(() => withdrawalDto({ eraseStoredLocations: false, outcome: "ACCEPTED",
    processedAt: "2026-12-08T06:30:00Z", processedBy: 1 }, { version: 1 }));
  assert.deepEqual((await createHttpInquirySource(after).get(7)).locationRevocation, { eraseStoredLocations: false,
    outcome: "ACCEPTED", processedAt: "2026.12.08 15:30", processedBy: "1", revocationId: null, revocationStatus: null });
  // 다른 유형은 locationRevocation이 없다
  const { api: other } = inquiryHttp(() => detailDto({ locationRevocation: null }));
  assert.equal((await createHttpInquirySource(other).get(4)).locationRevocation, null);

  for (const bad of [
    detailDto({ locationRevocation: { eraseStoredLocations: true, outcome: null } }),
    withdrawalDto({ eraseStoredLocations: "true" }),
    withdrawalDto({ outcome: "DONE", processedAt: "2026-12-08T06:30:00Z", processedBy: 1 }),
    withdrawalDto({ outcome: "ACCEPTED", processedAt: null, processedBy: 1 }),
    withdrawalDto({ outcome: "ACCEPTED", processedAt: "2026-12-08T06:30:00Z", processedBy: 1, revocationId: 55 }),
    withdrawalDto({ processedBy: 1 }),
    withdrawalDto({}, { locationRevocation: null }),
  ]) {
    const { api: broken } = inquiryHttp(() => bad);
    assert.equal(await codeOf(broken.get(7)), "INVALID_RESPONSE", JSON.stringify(bad));
  }
  for (const bad of [processedDto({ outcome: null }), processedDto({ version: -1 }), processedDto({ status: "DONE" })]) {
    const { api: broken } = inquiryHttp(() => bad);
    assert.equal(await codeOf(broken.processRevocation(7)), "INVALID_RESPONSE", JSON.stringify(bad));
  }
  const { api: elsewhere } = inquiryHttp(() => processedDto({ inquiryId: 8 }));
  assert.equal(await codeOf(createHttpInquirySource(elsewhere).processRevocation(7)), "INVALID_RESPONSE",
    "다른 문의의 결과를 이 문의에 덮어쓰지 않는다");
});

test("#956-S9 답변을 막는 409는 철회 미처리·종료 코드를 그대로 두고, 그 밖의 409는 CONFLICT다", async () => {
  for (const [code, expected] of [["INQUIRY_REVOCATION_REQUIRED", "INQUIRY_REVOCATION_REQUIRED"], ["INQUIRY_CLOSED", "INQUIRY_CLOSED"],
    ["CONFLICT", "CONFLICT"]] as const) {
    const { api } = inquiryHttp(() => new ApiError(409, code, "막힘"));
    assert.equal(await codeOf(api.answer(7, 0, "답")), expected, code);
  }
  const { api } = inquiryHttp(() => new ApiError(400, "VALIDATION", "위치정보 동의 철회 문의만 철회를 처리할 수 있어요."));
  assert.equal(await codeOf(api.processRevocation(4)), "VALIDATION");
});

test("#956-S9 처리 기한은 한국 시간으로 보낸 날 + 10일이고, 그 날이 지난 답변 대기 문의만 기한 지남이다", () => {
  // 한국 시간 11.20 11:00에 보낸 문의
  const sent = "2026-11-20T02:00:00Z";
  assert.deepEqual(withdrawalDeadline(sent, "WAITING", new Date("2026-11-30T14:59:59Z")), { deadline: "2026.11.30", overdue: false },
    "기한 날 한국 시간 23:59:59까지는 기한 안이다");
  assert.deepEqual(withdrawalDeadline(sent, "WAITING", new Date("2026-11-30T15:00:00Z")), { deadline: "2026.11.30", overdue: true });
  assert.equal(withdrawalDeadline(sent, "ANSWERED", new Date("2026-12-31T00:00:00Z")).overdue, false, "답한 문의는 강조하지 않는다");
  assert.equal(withdrawalDeadline(sent, "CLOSED", new Date("2026-12-31T00:00:00Z")).overdue, false);
  // UTC로는 11.20이지만 한국 시간으로는 11.21에 보낸 문의
  assert.equal(withdrawalDeadline("2026-11-20T15:30:00Z", "WAITING", new Date("2026-11-21T00:00:00Z")).deadline, "2026.12.01");
});

test("#956-S9 처리 결과에 맞는 답변 문구를 채우고, 탈퇴로 종료된 문의는 문구가 없다", () => {
  assert.match(revocationAnswerTemplate("ACCEPTED", false)!, /위치 기능은 쓸 수 없고, 저장된 위치는 그대로 남아 있어요/);
  assert.match(revocationAnswerTemplate("ACCEPTED", true)!, /위치·장소 이름, 기억핀, 산책 기록을 지우고 있어요/);
  assert.equal(revocationAnswerTemplate("ON_HOLD", true),
    "문의를 보내신 뒤 위치 이용에 다시 동의하셔서 철회를 처리하지 않았어요. 지금도 철회를 원하시면 문의하기로 다시 요청해 주세요.");
  assert.match(revocationAnswerTemplate("ON_HOLD", false)!, /현재 철회 범위를 확인하고 다시 요청/);
  assert.equal(revocationAnswerTemplate("MEMBER_NOT_FOUND", false), null);
  assert.deepEqual(["PROCESSING", "COMPLETED", "NONE"].map(revocationStatusLabel), ["지우는 중", "삭제 완료", "NONE"]);
});

test("#956-S9 데모 출처도 철회를 처리하기 전에는 답변을 막고, 처리하면 결과와 새 version으로 답할 수 있으며 다시 눌러도 같은 결과다", async () => {
  const source = createPreviewInquirySource();
  const waiting = await source.list("WAITING", 1);
  const overdue = waiting.items.find((item) => item.id === 1)!;
  assert.equal(overdue.deadline, "2026.11.30");
  assert.equal(overdue.overdue, true, "기한이 지난 답변 대기 철회 요청은 강조한다");
  assert.equal(waiting.items.find((item) => item.id === 7)!.deadline, "2026.12.18");
  assert.equal(waiting.items.find((item) => item.id === 4)!.deadline, null);

  const read = await source.get(7);
  assert.equal(read.locationRevocation?.outcome, null);
  assert.equal(await codeOf(source.answer(7, read.version, "답")), "INQUIRY_REVOCATION_REQUIRED");
  const processed = await source.processRevocation(7);
  assert.equal(processed.outcome, "ACCEPTED");
  assert.equal(processed.revocationId, null, "동의만 철회면 삭제 작업이 없다");
  assert.equal(processed.version, read.version + 1);
  assert.deepEqual(await source.processRevocation(7), processed, "다시 눌러도 저장된 결과다");
  assert.equal(await codeOf(source.answer(7, read.version, "처리 전 version")), "CONFLICT");
  const saved = await source.answer(7, processed.version, revocationAnswerTemplate("ACCEPTED", false)!);
  assert.equal(saved.status, "ANSWERED");

  const erase = await source.processRevocation(1);
  assert.deepEqual([erase.revocationId, erase.revocationStatus], ["9001", "PROCESSING"], "저장 위치 삭제는 작업이 생긴다");
  assert.equal(await codeOf(source.processRevocation(4)), "VALIDATION", "위치 철회가 아닌 문의는 처리하지 않는다");
  assert.equal((await source.get(2)).locationRevocation?.outcome, "MEMBER_NOT_FOUND");
});

test("#1019-S4 상세 조회로 읽은 삭제 작업은 ‘삭제 작업’이고 처리 당시라는 말이 없으며, 지우는 중이면 다시 열라는 안내가, 삭제 완료면 안내가 없다", () => {
  const revocation = (revocationStatus: string | null, revocationId: string | null = "50") => ({ eraseStoredLocations: true,
    outcome: "ACCEPTED" as const, processedAt: "2026.12.09 15:00", processedBy: "1", revocationId, revocationStatus });
  const processing = revocationJobView(revocation("PROCESSING"), false)!;
  assert.equal(processing.label, "삭제 작업");
  assert.equal(processing.value, "ID 50 · 지우는 중");
  assert.equal(processing.note, "저장 위치를 지우는 중이에요. 상세를 다시 열면 지금 상태를 볼 수 있어요.");
  assert.doesNotMatch(`${processing.label}${processing.note}`, /처리 당시|6번/);
  assert.deepEqual(revocationJobView(revocation("COMPLETED"), false), { label: "삭제 작업", value: "ID 50 · 삭제 완료", note: null });
  assert.equal(revocationJobView(revocation(null, null), false), null, "동의만 철회면 삭제 작업 줄이 없다");
  assert.equal(revocationJobView(revocation("PROCESSING"), true)!.label, "삭제 작업 (처리 당시)");
});

test("#1019-S6 철회를 다시 처리하면 결과는 처리 응답으로 정하고 상세를 다시 읽어 지금 상태를 보이며, 다시 읽기가 실패하면 처리 당시 값과 처리 응답의 version이 남는다", async () => {
  const before = { ...(await createPreviewInquirySource().get(1)) };
  // 첫 처리 응답을 잃은 뒤 다시 누른 응답: 처음 저장한 PROCESSING이다. 그 사이 작업은 끝났다
  const processed = { outcome: "ACCEPTED" as const, processedAt: "2026.12.09 15:00", processedBy: "1", revocationId: "50",
    revocationStatus: "PROCESSING", status: "WAITING" as const, version: before.version + 1 };
  const current = { ...before, version: processed.version, locationRevocation: { ...before.locationRevocation!, ...processed,
    revocationStatus: "COMPLETED" } };
  const calls: string[] = [];
  const source = (get: () => Promise<typeof current>) => ({
    list: async () => { throw new Error("unused"); },
    answer: async () => { throw new Error("unused"); },
    processRevocation: async (id: number) => { calls.push(`POST ${id}`); return processed; },
    get: async (id: number) => { calls.push(`GET ${id}`); return get(); },
  });

  const reloaded = await processRevocationAndReload(source(async () => current), before);
  assert.deepEqual(calls, ["POST 1", "GET 1"], "처리한 뒤 상세를 한 번 다시 읽는다");
  assert.equal(reloaded.processed.outcome, "ACCEPTED", "결과 안내는 처리 응답으로 정한다");
  assert.equal(reloaded.fromProcessResponse, false);
  assert.equal(reloaded.changedAfterProcess, false);
  assert.deepEqual(revocationJobView(reloaded.inquiry.locationRevocation!, reloaded.fromProcessResponse),
    { label: "삭제 작업", value: "ID 50 · 삭제 완료", note: null });

  const failed = await processRevocationAndReload(source(async () => { throw new ApplicationError("NETWORK", ""); }), before);
  assert.equal(failed.fromProcessResponse, true);
  assert.equal(failed.inquiry.version, processed.version, "답변은 처리 응답의 version으로 저장한다");
  assert.equal(failed.inquiry.locationRevocation!.eraseStoredLocations, before.locationRevocation!.eraseStoredLocations);
  assert.deepEqual(revocationJobView(failed.inquiry.locationRevocation!, failed.fromProcessResponse)?.value, "ID 50 · 지우는 중");
  assert.equal(revocationJobView(failed.inquiry.locationRevocation!, true)!.label, "삭제 작업 (처리 당시)");
  // 다시 읽기가 실패하면 그 사이 작업이 끝났는지 모르므로 지우는 중이라고 단정하지 않는다 (PR #1085 리뷰)
  assert.equal(revocationJobView(failed.inquiry.locationRevocation!, true)!.note, REVOCATION_STATUS_UNKNOWN);
  assert.equal(failed.changedAfterProcess, false);

  // 처리와 다시 읽기 사이에 다른 관리자가 먼저 답했으면 다시 읽은 version이 처리 응답보다 크다.
  // 화면은 이 표시로 답변 문구를 채우지 않고 최신 답변과 충돌 안내를 보인다 (PR #1085 리뷰)
  const answered = { ...current, version: processed.version + 1, status: "ANSWERED" as const, answer: "먼저 단 답변" };
  const raced = await processRevocationAndReload(source(async () => answered), before);
  assert.equal(raced.changedAfterProcess, true);
  assert.equal(raced.inquiry.answer, "먼저 단 답변");

  // 다른 관리자가 이미 처리하고 답한 문의를 열어 둔 화면에서 누르면, 처리 응답부터 답변된 version(읽은 version + 2)이다.
  // 다시 읽은 version이 같아도 바뀐 것으로 본다 (PR #1085 재리뷰)
  const answeredFirst = { ...processed, status: "ANSWERED" as const, version: before.version + 2 };
  const answeredSource = (get: () => Promise<typeof current>) => ({ ...source(get),
    processRevocation: async () => answeredFirst });
  const sameVersion = await processRevocationAndReload(answeredSource(async () => ({ ...answered, version: answeredFirst.version })), before);
  assert.equal(sameVersion.fromProcessResponse, false);
  assert.equal(sameVersion.changedAfterProcess, true);
  assert.equal(sameVersion.inquiry.answer, "먼저 단 답변");
  // 그때 다시 읽기도 실패하면 최신 답변을 모르므로 읽은 version·답변을 남겨, 최신 불러오기 전 저장은 서버가 409로 막는다
  const unknown = await processRevocationAndReload(answeredSource(async () => { throw new ApplicationError("NETWORK", ""); }), before);
  assert.equal(unknown.fromProcessResponse, true);
  assert.equal(unknown.changedAfterProcess, true);
  assert.equal(unknown.inquiry.version, before.version, "새 version으로 저장하지 않는다");
  assert.equal(unknown.inquiry.answer, before.answer);
  assert.equal(unknown.inquiry.locationRevocation!.outcome, "ACCEPTED", "처리 결과는 보인다");

  const denied = await processRevocationAndReload(source(async () => { throw new ApplicationError("FORBIDDEN", ""); }), before);
  assert.equal((denied.reloadError as ApplicationError).code, "FORBIDDEN", "권한 거절은 화면이 다른 요청과 같이 처리한다");

  await assert.rejects(processRevocationAndReload({ ...source(async () => current),
    processRevocation: async () => { throw new ApplicationError("NOT_FOUND", ""); } }, before), "처리 실패는 다시 읽지 않고 그대로 알린다");
});
