import assert from "node:assert/strict";
import test from "node:test";
import { createHttpInquirySource } from "../features/admin/api/adminInquirySource.ts";
import { createPreviewInquirySource, previewInquiries } from "../features/admin/utils/inquiryPreviewData.ts";
import {
  answerLength, inquirySearch, normalizeAnswerInput, parseInquiryId, parseInquiryPage, readInquirySearch,
} from "../features/admin/utils/inquiryListState.ts";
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
    memberWithdrawn: false, createdAt: "2026.12.04 18:10", status: "WAITING", answeredAt: null,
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
  assert.deepEqual(waiting.items.map((item) => item.id), [4, 5, 6], "답변 대기는 먼저 온 순서다");
  assert.equal(waiting.items[2].memberName, "탈퇴한 회원");
  assert.deepEqual((await source.list("ALL", 1)).items.map((item) => item.id), [6, 5, 4, 3, 2], "전체는 최신순이다");

  const read = await source.get(4);
  await source.simulateOtherAnswer!(4);
  assert.equal(await codeOf(source.answer(4, read.version, "늦은 답변")), "CONFLICT");
  const latest = await source.get(4);
  assert.equal(latest.answer, "다른 관리자가 먼저 남긴 예시 답변이에요.");
  const saved = await source.answer(4, latest.version, "  최신을 보고 고친 답변  ");
  assert.equal(saved.answer, "최신을 보고 고친 답변");
  assert.equal(saved.version, latest.version + 1);
  assert.deepEqual((await source.list("WAITING", 1)).items.map((item) => item.id), [5, 6], "답한 문의는 대기 목록에서 빠진다");
  assert.equal(await codeOf(source.answer(2, 1, "종료된 문의")), "CONFLICT", "종료된 문의에는 답하지 않는다");
  assert.equal(await codeOf(source.answer(99, 0, "답")), "NOT_FOUND");
  assert.equal(await codeOf(source.answer(5, 0, "  ")), "VALIDATION");
  assert.equal(previewInquiries.find((item) => item.id === 4)?.answer, null, "예시 원본은 바뀌지 않는다");
});
