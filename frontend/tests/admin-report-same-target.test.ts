import assert from "node:assert/strict";
import test from "node:test";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import { createAdminPreview, createPreviewReportSource, type PreviewReport } from "../features/admin/utils/adminPreviewData.ts";
import {
  reportBundle, reportBundleDoneMessage, reportBundleLabel, reportDecideFailure, reportDecision, reportMineNotice,
} from "../features/admin/utils/reportDecideState.ts";
import { samePendingBadge } from "../features/admin/utils/reportListState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

// 같은 글 대기 신고 보기와 묶어서 처리의 화면 쪽 (docs/admin/report-same-target.md #1088-S1~S3·S5~S7·S9)

const itemDto = (overrides: Record<string, unknown> = {}) => ({
  reportId: 11, targetType: "POST", targetId: 7, status: "PENDING", reasonType: "SPAM",
  createdAt: "2026-12-05T05:00:00Z", snapshotTitle: "광고 글", snapshotExpired: false, targetState: "VISIBLE",
  targetPendingCount: 3, ...overrides,
});

const samePendingDto = (overrides: Record<string, unknown> = {}) => ({
  reportId: 11, version: 0, reasonType: "SPAM", createdAt: "2026-12-05T04:00:00Z", sameVersion: true, mine: false, ...overrides,
});

const detailDto = (overrides: Record<string, unknown> = {}) => ({
  reportId: 13, targetType: "POST", targetId: 7, reporterId: 12, authorId: 3,
  status: "PENDING", reasonType: "SPAM", reasonDetail: null,
  createdAt: "2026-12-05T05:00:00Z", version: 0, snapshotExpired: false,
  snapshot: { title: "광고 글", body: "본문", categoryCode: "LIFE", targetVersion: 2, images: [] },
  targetState: "VISIBLE", targetVersion: 2, processedBy: null, processedAt: null, resolutionNote: null,
  samePending: [samePendingDto(), samePendingDto({ reportId: 12, version: 1, reasonType: "ABUSE", sameVersion: false })],
  samePendingMore: false, alsoDecidedCount: null,
  ...overrides,
});

const processedDto = (overrides: Record<string, unknown> = {}) => detailDto({
  status: "RESOLVED", version: 1, targetState: "HIDDEN", targetVersion: 3, processedBy: 1,
  processedAt: "2026-12-08T01:00:00Z", resolutionNote: "반복 신고 확인", samePending: [], alsoDecidedCount: 2, ...overrides,
});

type Call = { method: string; path: string; body?: unknown };

function reportHttp(respond: (call: Call) => unknown) {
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

test("#1088-S1 목록의 같은 글 대기 수로 대기 신고는 2건부터, 처리·기각 신고는 1건부터 배지를 붙인다", async () => {
  const { api } = reportHttp(() => ({
    items: [itemDto(), itemDto({ reportId: 10, targetId: 8, targetPendingCount: 1 }),
      itemDto({ reportId: 9, status: "DISMISSED", targetPendingCount: 3 })],
    nextCursor: null,
  }));
  const page = await api.list({ status: "PENDING", cursor: null });
  assert.deepEqual(page.items.map((row) => [row.reportId, row.targetPendingCount, samePendingBadge(row)]), [
    ["11", 3, "같은 글 대기 3건"], ["10", 1, null], ["9", 3, "같은 글 대기 3건"],
  ]);
  assert.equal(samePendingBadge({ status: "RESOLVED", targetPendingCount: 1 }), "같은 글 대기 1건");
  assert.equal(samePendingBadge({ status: "RESOLVED", targetPendingCount: 0 }), null);

  // 새 필드가 없는 응답이면 배지를 두지 않는다. 값이 정수가 아니면 계약과 다른 응답이다
  const old = await reportHttp(() => ({ items: [{ ...itemDto(), targetPendingCount: undefined }], nextCursor: null }))
    .api.list({ status: "PENDING", cursor: null });
  assert.deepEqual([old.items[0].targetPendingCount, samePendingBadge(old.items[0])], [null, null]);
  for (const targetPendingCount of [-1, 1.5, "3", null]) {
    const cause = await failureOf(reportHttp(() => ({ items: [itemDto({ targetPendingCount })], nextCursor: null }))
      .api.list({ status: "PENDING", cursor: null }));
    assert.ok(cause instanceof ApplicationError && cause.code === "INVALID_RESPONSE", String(targetPendingCount));
  }
});

test("#1088-S2 상세의 같은 글 다른 대기 신고를 ID 순서 그대로 받고, 모양이 다르면 상세를 쓰지 않는다", async () => {
  const detail = await reportHttp(() => detailDto()).api.detail("13");
  assert.deepEqual(detail.samePending, [
    { reportId: "11", version: 0, reasonType: "SPAM", createdAt: "2026-12-05T04:00:00Z", sameVersion: true, mine: false },
    { reportId: "12", version: 1, reasonType: "ABUSE", createdAt: "2026-12-05T04:00:00Z", sameVersion: false, mine: false },
  ]);
  assert.equal(detail.samePendingMore, false);
  assert.equal(detail.alsoDecidedCount, null);

  // 필드가 없는 예전 응답은 표·함께 처리 안내 없이 보인다
  const old = await reportHttp(() => ({ ...detailDto(), samePending: undefined, samePendingMore: undefined, alsoDecidedCount: undefined }))
    .api.detail("13");
  assert.deepEqual([old.samePending, old.samePendingMore, reportBundle(old).others], [null, false, []]);

  for (const broken of [
    { samePending: [samePendingDto({ reportId: 13 })] },
    { samePending: [samePendingDto({ sameVersion: "true" })] },
    { samePending: [samePendingDto({ mine: undefined })] },
    { samePending: [samePendingDto({ reasonType: "UNKNOWN" })] },
    { samePending: [samePendingDto({ version: -1 })] },
    { samePending: [], samePendingMore: undefined },
    { samePending: null },
    { alsoDecidedCount: -1 },
  ]) {
    const cause = await failureOf(reportHttp(() => detailDto(broken)).api.detail("13"));
    assert.ok(cause instanceof ApplicationError && cause.code === "INVALID_RESPONSE", JSON.stringify(broken));
  }
});

test("#1088-S3 처리하면 같은 글 대기 신고의 ID·버전이 늘 요청에 담기고, 처리 뒤 신고 수를 안내한다", async () => {
  const { calls, api } = reportHttp(({ method }) => method === "GET" ? detailDto() : processedDto());
  const detail = await api.detail("13");
  const decided = await api.decide("13", reportDecision(detail, "RESOLVED", " 반복 신고 확인 ")!);
  assert.deepEqual(calls[1].body, {
    resolution: "RESOLVED", version: 0, targetVersion: 2, note: "반복 신고 확인",
    alsoDecide: [{ reportId: 11, version: 0 }, { reportId: 12, version: 1 }],
  });
  assert.deepEqual([decided.status, decided.alsoDecidedCount, decided.samePending], ["RESOLVED", 2, []]);
  assert.equal(reportBundleDoneMessage(decided), "신고 3건을 처리했어요.");
  assert.equal(reportBundleDoneMessage({ ...decided, status: "DISMISSED" }), "신고 3건을 기각했어요.");
  // 한 건만 처리했으면 지금처럼 따로 안내하지 않는다
  assert.equal(reportBundleDoneMessage({ ...decided, alsoDecidedCount: 0 }), null);
});

test("#1088-S5 묶은 신고 중 하나가 그 사이 바뀌어 409면 입력을 남기고, 최신 상세의 대기 신고로 안내가 바뀐다", async () => {
  let samePending = [samePendingDto(), samePendingDto({ reportId: 12, version: 1, sameVersion: false })];
  const { api } = reportHttp(({ method }) => method === "GET" ? detailDto({ samePending })
    : new ApiError(409, "CONFLICT", "충돌"));
  const seen = await api.detail("13");
  // 다른 관리자가 12를 먼저 기각했다
  samePending = [samePendingDto()];
  const failure = reportDecideFailure(await failureOf(api.decide("13", reportDecision(seen, "RESOLVED", "광고")!)));
  assert.equal(failure.kind, "conflict");

  const latest = await api.detail("13");
  assert.equal(reportBundleLabel(reportBundle(latest)), "같은 글 대기 신고 1건도 같은 결과로 처리돼요");
  assert.deepEqual(reportDecision(latest, "RESOLVED", "광고")?.alsoDecide, [{ reportId: 11, version: 0 }]);
});

test("#1088-S6 처리 응답에 그 사이 들어온 같은 글 신고가 있으면 그대로 받아 표에 남긴다", async () => {
  const { api } = reportHttp(({ method }) => method === "GET" ? detailDto()
    : processedDto({ samePending: [samePendingDto({ reportId: 20 })] }));
  const detail = await api.detail("13");
  const decided = await api.decide("13", reportDecision(detail, "RESOLVED", "광고")!);
  assert.deepEqual(decided.samePending?.map(({ reportId }) => reportId), ["20"]);
});

test("#1088-S7 내가 신고한 같은 글 신고는 묶지 않고 안내만 하며 요청에도 넣지 않는다", async () => {
  const detail = await reportHttp(() => detailDto({
    samePending: [samePendingDto(), samePendingDto({ reportId: 12, mine: true })],
  })).api.detail("13");
  const bundle = reportBundle(detail);
  assert.deepEqual([bundle.others.map(({ reportId }) => reportId), bundle.mineCount], [["11"], 1]);
  assert.equal(reportBundleLabel(bundle), "같은 글 대기 신고 1건도 같은 결과로 처리돼요");
  assert.equal(reportMineNotice(bundle.mineCount), "내가 신고한 1건은 묶지 않아요. 다른 관리자가 처리해야 해요.");
  assert.deepEqual(reportDecision(detail, "RESOLVED", "광고")?.alsoDecide, [{ reportId: 11, version: 0 }]);

  // 모두 내가 신고했으면 함께 처리 안내 없이 내 신고 안내만 남고 묶지 않는다
  const onlyMine = await reportHttp(() => detailDto({ samePending: [samePendingDto({ mine: true })] })).api.detail("13");
  assert.deepEqual([reportBundle(onlyMine).others.length, reportBundle(onlyMine).mineCount], [0, 1]);
  assert.equal(reportDecision(onlyMine, "RESOLVED", "광고")?.alsoDecide, undefined);
});

test("#1088-S9 함께 처리 안내는 다른 버전 수를 함께 보이고 요청에 늘 담긴다. 같은 글 대기 신고가 없으면 지금과 같은 요청이다. 데모도 업무 API 없이 묶어 처리한다", async () => {
  const detail = await reportHttp(() => detailDto()).api.detail("13");
  assert.equal(reportBundleLabel(reportBundle(detail)), "같은 글 대기 신고 2건도 같은 결과로 처리돼요 (다른 버전 1건 포함)");
  assert.equal(reportDecision(detail, "DISMISSED", "정상 글")?.alsoDecide?.length, 2);
  for (const samePending of [[], undefined]) {
    const alone = await reportHttp(() => detailDto({ samePending, samePendingMore: samePending ? false : undefined })).api.detail("13");
    const decision = reportDecision(alone, "DISMISSED", "정상 글");
    assert.ok(decision && !("alsoDecide" in decision), "같은 글 대기 신고가 없으면 한 건만 처리한다");
  }

  // 데모: 1004와 같은 글에 1000(다른 버전)과 990(데모 관리자가 신고)이 대기다
  let reports: PreviewReport[] = createAdminPreview().reports;
  const demo = createPreviewReportSource(reports, (next) => { reports = next; });
  const pending = await demo.list({ status: "PENDING", cursor: null });
  assert.equal(samePendingBadge(pending.items.find(({ reportId }) => reportId === "1004")!), "같은 글 대기 3건");
  const before = await demo.detail("1004");
  assert.deepEqual(before.samePending?.map(({ reportId, sameVersion, mine }) => [reportId, sameVersion, mine]),
    [["990", true, true], ["1000", false, false]]);
  const bundle = reportBundle(before);
  assert.equal(reportBundleLabel(bundle), "같은 글 대기 신고 1건도 같은 결과로 처리돼요 (다른 버전 1건 포함)");
  assert.equal(bundle.mineCount, 1);

  const decided = await demo.decide("1004", reportDecision(before, "RESOLVED", "반복 광고")!);
  assert.deepEqual([decided.status, decided.alsoDecidedCount, decided.targetState], ["RESOLVED", 1, "HIDDEN"]);
  assert.equal(reportBundleDoneMessage(decided), "신고 2건을 처리했어요.");
  assert.deepEqual(decided.samePending?.map(({ reportId }) => reportId), ["990"], "내가 신고한 것은 대기로 남는다");
  assert.deepEqual(reports.filter(({ id }) => ["1004", "1000", "990"].includes(id)).map(({ id, status, memo }) => [id, status, memo]),
    [["1004", "처리 완료", "반복 광고"], ["1000", "처리 완료", "반복 광고"], ["990", "대기", undefined]]);

  // 데모도 그 사이 처리된 신고를 묶으면 409, 내가 신고한 것을 묶으면 403과 같은 코드다
  const next = createPreviewReportSource(reports);
  const stale = await failureOf(next.decide("990", { resolution: "DISMISSED", version: 0, targetVersion: 5, note: "x",
    alsoDecide: [{ reportId: 1000, version: 0 }] }));
  assert.ok(stale instanceof ApplicationError && stale.code === "CONFLICT");
  const own = await failureOf(next.decide("990", { resolution: "DISMISSED", version: 0, targetVersion: 5, note: "x" }));
  assert.ok(own instanceof ApplicationError && own.code === "FORBIDDEN");
});
