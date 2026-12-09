import assert from "node:assert/strict";
import test from "node:test";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import type { AdminReportDetailItem } from "../features/admin/types/adminReport.ts";
import { createAdminPreview, createPreviewReportSource, type PreviewReport } from "../features/admin/utils/adminPreviewData.ts";
import {
  REPORT_CONFLICT_MESSAGE, REPORT_NOTE_ERROR, hidesOnlyReport, isDecided, reportDecideFailure, reportDecision,
  reportResolutionLabels,
} from "../features/admin/utils/reportDecideState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, createApiClient, type ApiClient } from "../lib/http/apiClient.ts";

const detailDto = (overrides: Record<string, unknown> = {}) => ({
  reportId: 101, targetType: "POST", targetId: 7, reporterId: 12, authorId: 3,
  status: "PENDING", reasonType: "SPAM", reasonDetail: null,
  createdAt: "2026-12-05T05:00:00Z", version: 0, snapshotExpired: false,
  snapshot: { title: "신고 당시 제목", body: "신고 당시 본문", categoryCode: "LIFE", targetVersion: 3, images: [] },
  targetState: "VISIBLE", targetVersion: 3, processedBy: null, processedAt: null, resolutionNote: null,
  ...overrides,
});

const processedDto = (overrides: Record<string, unknown> = {}) => detailDto({
  status: "RESOLVED", version: 1, targetState: "HIDDEN", targetVersion: 4,
  processedBy: 1, processedAt: "2026-12-08T01:00:00Z", resolutionNote: "광고 글 확인", ...overrides,
});

type Call = { method: string; path: string; body?: unknown };

function decideHttp(respond: (call: Call) => unknown) {
  const calls: Call[] = [];
  const answer = async (call: Call) => {
    calls.push(call);
    const result = respond(call);
    if (result instanceof Error) throw result;
    return result;
  };
  const http = {
    get: (path: string) => answer({ method: "GET", path }),
    patch: (path: string, body: unknown) => answer({ method: "PATCH", path, body }),
  } as unknown as ApiClient;
  return { calls, api: createAdminReportApi(http) };
}

const failureOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return cause;
  }
  assert.fail("요청이 실패해야 한다");
};

test("#746-S1 대기 신고를 게시글 숨김·기각으로 저장하면 지금 상세의 version·targetVersion과 공백을 지운 메모로 PATCH가 나가고, 처리된 상세를 그대로 돌려준다", async () => {
  const { calls, api } = decideHttp(({ body }) => processedDto({
    status: (body as { resolution: string }).resolution, resolutionNote: (body as { note: string }).note,
  }));
  const pending = await decideHttp(() => detailDto()).api.detail("101");

  const resolve = reportDecision(pending, "RESOLVED", "  광고 글 확인  ");
  assert.deepEqual(resolve, { resolution: "RESOLVED", version: 0, targetVersion: 3, note: "광고 글 확인" });
  const resolved = await api.decide("101", resolve);
  assert.deepEqual(calls, [{ method: "PATCH", path: "/admin/reports/101", body: resolve }], "상세 GET은 다시 나가지 않는다");
  assert.ok(isDecided(resolved));
  assert.deepEqual([resolved.status, resolved.processedBy, resolved.resolutionNote], ["RESOLVED", "1", "광고 글 확인"]);

  const dismiss = reportDecision(pending, "DISMISSED", "규정 위반 아님");
  assert.equal(dismiss?.resolution, "DISMISSED");
  assert.equal((await api.decide("101", dismiss!)).status, "DISMISSED");
  assert.deepEqual([reportResolutionLabels.RESOLVED, reportResolutionLabels.DISMISSED], ["게시글 숨김", "기각"]);
});

test("#746-S2 메모가 비었거나 공백뿐이거나 500자를 넘으면 요청을 만들지 않고, 공개 글이 아니면 신고만 처리된다고 안내하며, 대상이 없으면 targetVersion은 null이다", async () => {
  const deleted = await decideHttp(() => detailDto({ targetState: "DELETED" })).api.detail("101");
  for (const note of ["", "   ", "\n\t", "가".repeat(501)]) assert.equal(reportDecision(deleted, "RESOLVED", note), null);
  assert.equal(REPORT_NOTE_ERROR, "처리 메모는 1~500자로 입력해 주세요.");
  assert.ok(hidesOnlyReport(deleted), "‘게시글 숨김’ 옆에 ‘공개 글이 아니라 신고만 처리돼요’가 보인다");

  assert.equal(reportDecision(deleted, "RESOLVED", " 가 ")?.note, "가");
  assert.equal(reportDecision(deleted, "RESOLVED", ` ${"가".repeat(500)} `)?.note.length, 500);
  const missing = await decideHttp(() => detailDto({ targetState: "MISSING", targetVersion: null })).api.detail("101");
  assert.equal(reportDecision(missing, "DISMISSED", "대상 없음")?.targetVersion, null);
  assert.ok(hidesOnlyReport(missing));
  const hidden = await decideHttp(() => detailDto({ targetState: "HIDDEN" })).api.detail("101");
  assert.ok(hidesOnlyReport(hidden));
  const visible = await decideHttp(() => detailDto()).api.detail("101");
  assert.equal(hidesOnlyReport(visible), false);
});

test("#746-S3 409는 ‘최신 불러오기’ 안내로 바꾸고, 다시 읽은 신고가 대기면 새 targetVersion으로 저장한다", async () => {
  let targetVersion = 3;
  const { calls, api } = decideHttp(({ method, body }) => {
    if (method === "GET") return detailDto({ targetVersion });
    return (body as { targetVersion: number }).targetVersion === targetVersion
      ? processedDto() : new ApiError(409, "CONFLICT", "충돌");
  });
  const seen = await api.detail("101");
  targetVersion = 4;
  const failure = reportDecideFailure(await failureOf(api.decide("101", reportDecision(seen, "RESOLVED", "광고")!)));
  assert.deepEqual(failure, { kind: "conflict", message: REPORT_CONFLICT_MESSAGE });
  assert.equal(REPORT_CONFLICT_MESSAGE, "이미 처리됐거나 다른 관리자가 먼저 바꾼 신고예요. 다시 불러와 주세요.");

  // ‘최신 불러오기’는 상세를 한 번 다시 읽고, 대기면 남은 메모로 새 버전을 보낸다
  const latest = await api.detail("101");
  assert.equal(latest.status, "PENDING");
  const retried = await api.decide("101", reportDecision(latest, "RESOLVED", "광고")!);
  assert.equal(retried.status, "RESOLVED");
  assert.deepEqual(calls.map(({ method, body }) => [method, (body as { targetVersion?: number } | undefined)?.targetVersion]),
    [["GET", undefined], ["PATCH", 3], ["GET", undefined], ["PATCH", 4]], "같은 요청이 자동으로 다시 나가지 않는다");

  // 다른 관리자가 먼저 기각했으면 다시 읽은 상세가 처리된 상태라 입력 없이 처리 정보가 보인다
  const { api: other } = decideHttp(() => processedDto({ status: "DISMISSED" }));
  assert.ok(isDecided(await other.detail("101")));
});

test("#746-S4 400은 서버 문구, 401은 로그인, 403은 상세를 다시 읽어 가르고, 404·503은 안내 문구이며, 아직 대기이거나 다른 신고인 200은 상세를 다시 읽는다", async () => {
  const decision = { resolution: "RESOLVED" as const, version: 0, targetVersion: 3, note: "광고" };
  const failWith = async (error: Error) => reportDecideFailure(await failureOf(decideHttp(() => error).api.decide("101", decision)));

  assert.deepEqual(await failWith(new ApiError(400, "VALIDATION", "메모에 쓸 수 없는 문자가 있어요.")),
    { kind: "message", message: "메모에 쓸 수 없는 문자가 있어요." });
  assert.deepEqual(await failWith(new ApiError(401, "UNAUTHORIZED", "로그인")), { kind: "unauthorized" });
  assert.deepEqual(await failWith(new ApiError(403, "FORBIDDEN", "본인이 신고했거나 본인 글에 대한 신고는 처리할 수 없어요.")),
    { kind: "recheck", message: "본인이 신고했거나 본인 글에 대한 신고는 처리할 수 없어요." });
  assert.deepEqual(await failWith(new ApiError(404, "NOT_FOUND", "없음")), { kind: "message", message: "해당 신고를 찾을 수 없어요." });
  assert.deepEqual(await failWith(new ApiError(503, "X", "점검")),
    { kind: "message", message: "일시적으로 저장하지 못했어요. 다시 시도해 주세요." });
  assert.deepEqual(reportDecideFailure(new TypeError("Failed to fetch")),
    { kind: "message", message: "일시적으로 저장하지 못했어요. 다시 시도해 주세요." }, "네트워크 오류도 일시 오류다");

  // 아직 대기인 200은 저장 결과를 확인하지 못한 것이라 화면이 상세를 다시 읽는다
  const stillPending = await decideHttp(() => detailDto()).api.decide("101", decision);
  assert.equal(isDecided(stillPending), false);
  for (const dto of [processedDto({ reportId: 102 }), processedDto({ processedBy: null }), { ...processedDto(), status: "DONE" }]) {
    const failure = reportDecideFailure(await failureOf(decideHttp(() => dto).api.decide("101", decision)));
    assert.deepEqual(failure, { kind: "unconfirmed" }, JSON.stringify(dto).slice(0, 60));
  }

  // 처리 상태인데 처리 정보가 모두 없는 200도 저장 결과를 확인하지 못한 것이다. 상세 조회는 처리 API 전의 기존 행이라 그대로 받는다 (PR #1012 리뷰)
  const bare = { processedBy: null, processedAt: null, resolutionNote: null };
  for (const status of ["RESOLVED", "DISMISSED"]) {
    const saved = await decideHttp(() => processedDto({ status, ...bare })).api.decide("101", decision);
    assert.equal(isDecided(saved), false, `${status}인데 처리 정보가 없으면 상세를 다시 읽는다`);
    assert.equal((await decideHttp(() => processedDto({ status, ...bare })).api.detail("101")).processedAt, null,
      "상세 조회는 처리 정보 없는 기존 처리 행을 계속 보여 준다");
  }
  assert.equal(isDecided(await decideHttp(() => processedDto()).api.decide("101", decision)), true);
});

test("#746-S4 실제 응답 파서를 거쳐 200의 본문 JSON이 깨졌으면 일반 저장 실패가 아니라 결과를 확인하지 못한 것으로 보고 상세를 다시 읽는다", async () => {
  const decision = { resolution: "RESOLVED" as const, version: 0, targetVersion: 3, note: "광고" };
  const sent: string[] = [];
  const respondWith = (body: string, status = 200) => createAdminReportApi(createApiClient({ baseUrl: "", fetch: async (url, init) => {
    sent.push(`${init?.method} ${url}`);
    return new Response(body, { status, headers: { "Content-Type": "application/json" } });
  } }));
  const truncated = JSON.stringify(processedDto()).slice(0, 40);
  assert.deepEqual(reportDecideFailure(await failureOf(respondWith(truncated).decide("101", decision))), { kind: "unconfirmed" });
  assert.deepEqual(sent, ["PATCH /admin/reports/101"]);
  // 같은 파서로 온전한 200은 처리된 상세가 되고, 처리 정보가 빠진 200은 다시 읽을 대상이다
  assert.equal(isDecided(await respondWith(JSON.stringify(processedDto())).decide("101", decision)), true);
  assert.equal(isDecided(await respondWith(JSON.stringify(processedDto({ processedBy: null, processedAt: null, resolutionNote: null })))
    .decide("101", decision)), false);
  // 오류 응답은 지금처럼 HTTP 상태로 가른다
  assert.deepEqual(reportDecideFailure(await failureOf(respondWith(JSON.stringify({ code: "CONFLICT", message: "충돌" }), 409)
    .decide("101", decision))), { kind: "conflict", message: REPORT_CONFLICT_MESSAGE });
});

test("#746-S5 데모는 업무 API 없이 대기 예시 신고를 처리해 바뀐 예시 데이터를 넘기고, 이미 처리된 신고는 409와 같다", async () => {
  let reports: PreviewReport[] = createAdminPreview().reports;
  const pendingVisible = reports.find((report) => report.status === "대기" && report.targetStatus === "공개");
  assert.ok(pendingVisible, "공개 글의 대기 예시 신고가 있다");
  const source = createPreviewReportSource(reports, (next) => { reports = next; });
  const before = await source.detail(pendingVisible.id);
  const decided: AdminReportDetailItem = await source.decide(pendingVisible.id, reportDecision(before, "RESOLVED", " 데모 처리 ")!);
  assert.deepEqual([decided.status, decided.resolutionNote, decided.targetState], ["RESOLVED", "데모 처리", "HIDDEN"]);
  assert.ok(decided.processedAt !== null && decided.processedBy !== null);

  const next = createPreviewReportSource(reports, (changed) => { reports = changed; });
  const pendingPage = await next.list({ status: "PENDING", cursor: null });
  assert.ok(!pendingPage.items.some(({ reportId }) => reportId === pendingVisible.id), "대기 목록에서 빠진다");
  const again = await failureOf(next.decide(pendingVisible.id, reportDecision(before, "DISMISSED", "다시")!));
  assert.ok(again instanceof ApplicationError && again.code === "CONFLICT");
  assert.equal(reportDecideFailure(again).kind, "conflict");
});
