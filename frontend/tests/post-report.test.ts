import assert from "node:assert/strict";
import test from "node:test";
import { createReportApi } from "../features/report/api/reportApi.ts";
import { canSubmitPostReport } from "../features/report/utils/reportDialogState.ts";
import { reportFailure } from "../features/report/utils/reportFailure.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

type Call = { url: string; method?: string; body?: unknown };

function server(respond: () => Response = () => Response.json({ reportId: 1 }, { status: 201 })) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      calls.push({
        url: String(url),
        method: options?.method,
        body: options?.body ? JSON.parse(String(options.body)) : undefined,
      });
      return respond();
    },
  });
  return { api: createReportApi(http), calls };
}

test("#600-S2 글 id는 숫자로 보내고 상세 사유는 공백을 지워 값이 있을 때 보낸다", async () => {
  const { api, calls } = server();

  await api.reportPost("7", { reasonType: "SPAM" });
  await api.reportPost("7", { reasonType: "OTHER", reasonDetail: "  사진 속 차량 번호가 보여요  " });
  await api.reportPost("7", { reasonType: "SPAM", reasonDetail: "  광고 링크만 반복돼요  " });
  await api.reportPost("7", { reasonType: "SPAM", reasonDetail: "   " });
  await api.reportPost("7", { reasonType: "SPAM", reasonDetail: " \n\t " });

  const spamBody = { targetType: "POST", targetId: 7, reasonType: "SPAM" };
  const request = { url: "/api/v1/reports", method: "POST" };
  assert.deepEqual(calls, [
    { ...request, body: spamBody },
    { ...request, body: { ...spamBody, reasonType: "OTHER", reasonDetail: "사진 속 차량 번호가 보여요" } },
    { ...request, body: { ...spamBody, reasonDetail: "광고 링크만 반복돼요" } },
    { ...request, body: spamBody },
    { ...request, body: spamBody },
  ]);
});

test("#600-S2 공백을 지운 설명이 201자이거나 기타 설명이 비면 요청하지 않는다", async () => {
  const { api, calls } = server();
  const longest = "가".repeat(200);
  const tooLong = ` ${longest}나 `;

  for (const [reasonType, reasonDetail] of [
    ["OTHER", undefined],
    ["OTHER", " \n\t "],
    ["OTHER", tooLong],
    ["SPAM", tooLong],
  ] as const) {
    const input = `${reasonType} 설명 ${JSON.stringify(reasonDetail)}`;
    await assert.rejects(api.reportPost("7", { reasonType, reasonDetail }), { code: "VALIDATION" }, input);
    assert.deepEqual(calls, [], input);
  }

  for (const detail of ["가", longest]) {
    await api.reportPost("7", { reasonType: "OTHER", reasonDetail: ` \n${detail} ` });
  }
  assert.deepEqual(calls.map(({ body }) => body), ["가", longest].map((reasonDetail) => ({
    targetType: "POST", targetId: 7, reasonType: "OTHER", reasonDetail,
  })));
});

async function assertFailure(respond: () => Response, expected: ReturnType<typeof reportFailure>) {
  const { api } = server(respond);
  await assert.rejects(api.reportPost("7", { reasonType: "SPAM" }), (cause: unknown) => {
    assert.deepEqual(reportFailure(cause), expected);
    return true;
  });
}

test("#600-S3 중복 신고와 이미지 변경 409는 각각 서버 문구를 보여 준다", async () => {
  for (const message of ["이미 신고한 게시글이에요.", "게시글 이미지가 변경됐어요. 다시 신고해 주세요."]) {
    await assertFailure(
      () => Response.json({ code: "CONFLICT", message }, { status: 409 }),
      { kind: "message", message },
    );
  }
});

test("#600-S3 기타 실패는 서버 문구, 로그인 이동, 일반 안내를 구분한다", async () => {
  for (const { status, code, message } of [
    { status: 403, code: "FORBIDDEN", message: "내 글은 신고할 수 없어요." },
    { status: 400, code: "VALIDATION", message: "신고 설명을 확인해 주세요." },
  ]) {
    await assertFailure(
      () => Response.json({ code, message }, { status }),
      { kind: "message", message },
    );
  }

  await assertFailure(
    () => Response.json({ code: "UNAUTHORIZED", message: "로그인이 필요합니다." }, { status: 401 }),
    { kind: "login-required" },
  );

  const fallback = { kind: "message", message: "신고를 접수하지 못했어요. 잠시 뒤 다시 시도해 주세요." } satisfies ReturnType<typeof reportFailure>;
  await assertFailure(() => new Response(null, { status: 401 }), fallback);
  await assertFailure(() => Response.json({ message: "서버 내부 오류" }, { status: 500 }), fallback);
  await assertFailure(() => Response.json({ reportId: "1" }, { status: 201 }), fallback);
  await assertFailure(() => { throw new TypeError("네트워크 오류"); }, fallback);
});

test("#600-S4 접수하는 사이 글이 지워지면 404 본문에 관계없이 같은 문구를 보여 준다", async () => {
  const message = "신고할 글을 찾을 수 없어요.";
  for (const response of [
    Response.json({ code: "NOT_FOUND", message }, { status: 404 }),
    new Response(null, { status: 404 }),
    Response.json({ message: "다른 404 문구" }, { status: 404 }),
  ]) {
    await assertFailure(() => response, { kind: "message", message });
  }
});

test("#1091-S9 사유 선택, 기타 상세 사유, 접수 상태에 따라 신고 접수를 켠다", () => {
  const empty = { reasonType: null, reasonDetail: "", submitting: false };
  const spam = { ...empty, reasonType: "SPAM" } as const;
  const other = { ...empty, reasonType: "OTHER" } as const;

  assert.equal(canSubmitPostReport(empty), false, "사유를 고르지 않음");
  assert.equal(canSubmitPostReport({ ...empty, reasonDetail: "내용" }), false, "사유 없이 상세 사유만 입력");
  assert.equal(canSubmitPostReport(spam), true, "광고·홍보를 고르고 상세 사유를 비워 둠");
  assert.equal(canSubmitPostReport(other), false, "기타의 상세 사유를 비워 둠");
  assert.equal(canSubmitPostReport({ ...other, reasonDetail: " \n\t " }), false, "기타의 상세 사유가 공백뿐임");
  assert.equal(canSubmitPostReport({ ...other, reasonDetail: " 내용 " }), true, "기타의 상세 사유에 공백 아닌 글자가 있음");
  assert.equal(canSubmitPostReport({ ...spam, submitting: true }), false, "광고·홍보 신고를 접수 중임");
  assert.equal(canSubmitPostReport({ ...other, reasonDetail: "내용", submitting: true }), false, "기타 신고를 접수 중임");
});
