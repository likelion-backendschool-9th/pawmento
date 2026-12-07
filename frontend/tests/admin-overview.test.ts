import assert from "node:assert/strict";
import test from "node:test";
import { createAdminMetricsApi } from "../features/admin/api/adminMetricsApi.ts";
import { createServerOverviewSource } from "../features/admin/api/adminOverviewSource.ts";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import {
  PREVIEW_TODAY, createAdminPreview, createPreviewOverviewSource, previewDays,
} from "../features/admin/utils/adminPreviewData.ts";
import {
  activationDayLabel, activationRange, addDays, chartMax, errorPeriod, formatActivationRange, sectionFailure, type SectionResult,
} from "../features/admin/utils/overviewState.ts";
import { reportListLoad, type ReportListLoad } from "../features/admin/utils/reportListState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

function fakeHttp(respond: (path: string) => unknown) {
  const paths: string[] = [];
  const http = {
    get: async (path: string) => {
      paths.push(path);
      const result = respond(path);
      if (result instanceof Error) throw result;
      return result;
    },
  } as unknown as ApiClient;
  return { paths, metrics: createAdminMetricsApi(http), reports: createAdminReportApi(http) };
}

function days(from: string, values: [number, number][]) {
  return values.map(([signupCount, firstRecordCount], index) => ({ date: addDays(from, index), signupCount, firstRecordCount }));
}

function reportItem(id: number, overrides: Record<string, unknown> = {}) {
  return {
    reportId: id, targetType: "POST", targetId: id + 100, status: "PENDING", reasonType: "SPAM",
    createdAt: "2026-12-05T05:00:00Z", snapshotTitle: `신고 ${id}`, snapshotExpired: false, targetState: "VISIBLE", ...overrides,
  };
}

const isCode = (code: string) => (error: unknown) => error instanceof ApplicationError && error.code === code;

test("#752-S1 오늘을 종료일로 7일·30일 기간을 정해 조회하고, 0인 날을 그대로 두며 늦은 응답은 버린다", async () => {
  const week = activationRange("2026-12-05", 7);
  const month = activationRange("2026-12-05", 30);
  assert.deepEqual(week, { period: 7, from: "2026-11-29", to: "2026-12-05" });
  assert.deepEqual(month, { period: 30, from: "2026-11-06", to: "2026-12-05" });
  assert.equal(formatActivationRange(week), "2026.11.29–12.05");
  assert.equal(formatActivationRange(activationRange("2027-01-03", 7)), "2026.12.28–2027.01.03");
  assert.equal(activationDayLabel("2026-12-05"), "12/5");

  const weekDays = days(week.from, [[3, 1], [0, 0], [2, 2], [0, 0], [4, 1], [5, 3], [1, 0]]);
  const { paths, metrics } = fakeHttp((path) => path.includes("from=2026-11-29") ? weekDays : days(month.from, Array(30).fill([1, 1])));
  const result = await metrics.activation(week);
  await metrics.activation(month);
  assert.deepEqual(paths, [
    "/admin/metrics/activation?from=2026-11-29&to=2026-12-05",
    "/admin/metrics/activation?from=2026-11-06&to=2026-12-05",
  ]);
  assert.deepEqual(result, weekDays, "서버가 0으로 채운 날을 화면이 새로 만들거나 합치지 않는다");
  assert.equal(result.reduce((sum, day) => sum + day.signupCount, 0), 15, "카드는 기간 합계");
  assert.equal(chartMax(result), 10);
  assert.equal(chartMax(days("2026-12-01", [[31, 2]])), 40);

  // 7일 → 30일 → 7일로 바꾸면 30일 응답이 늦게 와도 화면을 바꾸지 않는다
  let load: ReportListLoad<string> = { key: "", request: 0 };
  load = reportListLoad(load, { type: "start", key: `${week.from}:${week.to}:0` });
  load = reportListLoad(load, { type: "start", key: `${month.from}:${month.to}:0` });
  const monthRequest = load.request;
  load = reportListLoad(load, { type: "start", key: `${week.from}:${week.to}:0` });
  load = reportListLoad(load, { type: "settle", request: monthRequest, result: "30일" });
  assert.equal(load.result, undefined);
  load = reportListLoad(load, { type: "settle", request: load.request, result: "7일" });
  assert.equal(load.result, "7일");

  // 7일 조회가 성공한 뒤 늦게 온 30일의 401·403은 버리고 7일 결과를 유지한다 (#855 리뷰)
  for (const code of ["UNAUTHORIZED", "FORBIDDEN"]) {
    let section: ReportListLoad<SectionResult<string>> = { key: "", request: 0 };
    section = reportListLoad(section, { type: "start", key: `${week.from}:${week.to}:0` });
    section = reportListLoad(section, { type: "start", key: `${month.from}:${month.to}:0` });
    const stale = section.request;
    section = reportListLoad(section, { type: "start", key: `${week.from}:${week.to}:0` });
    section = reportListLoad(section, { type: "settle", request: section.request, result: { state: "ready", value: "7일" } });
    section = reportListLoad(section, { type: "settle", request: stale, result: sectionFailure(code) });
    assert.deepEqual(section.result, { state: "ready", value: "7일" }, `늦은 ${code}가 현재 화면을 덮지 않는다`);
  }
});

test("#752-S2 집계 실패와 잘못된 응답은 오류로 구분하고 다시 시도는 같은 from·to로 조회하며, 401·403은 따로 알린다", async () => {
  const week = activationRange("2026-12-05", 7);
  const full = days(week.from, Array(7).fill([1, 1]));
  let fail = true;
  const { paths, metrics } = fakeHttp(() => {
    if (fail) { fail = false; return new ApiError(503, "UNAVAILABLE", "잠시 후 다시 시도해 주세요."); }
    return full;
  });
  await assert.rejects(metrics.activation(week), isCode("REQUEST_FAILED"));
  // 화면을 연 채 자정을 넘겨도 다시 시도는 실패한 요청의 from·to를 그대로 쓴다
  assert.deepEqual(await metrics.activation(week), full);
  assert.equal(paths[0], paths[1]);

  for (const broken of [
    full.slice(1), [...full.slice(0, 3), full[4], full[3], ...full.slice(5)], full.map((day, i) => i === 2 ? { ...day, signupCount: -1 } : day),
    full.map((day, i) => i === 2 ? { ...day, firstRecordCount: 1.5 } : day), { items: full }, null,
  ]) {
    await assert.rejects(fakeHttp(() => broken).metrics.activation(week), isCode("INVALID_RESPONSE"));
  }

  const summary = { pending: 3, resolved: 1, dismissed: 1, unclassified: 0, total: 5 };
  assert.deepEqual(await fakeHttp(() => summary).reports.summary(), summary);
  for (const broken of [{ ...summary, total: 6 }, { ...summary, pending: -1, total: 1 }, { ...summary, unclassified: undefined }, null]) {
    await assert.rejects(fakeHttp(() => broken).reports.summary(), isCode("INVALID_RESPONSE"));
  }

  for (const [status, code] of [[401, "UNAUTHORIZED"], [403, "FORBIDDEN"]] as const) {
    const { metrics: deniedMetrics, reports } = fakeHttp(() => new ApiError(status, "ERROR", "거부"));
    await assert.rejects(deniedMetrics.activation(week), isCode(code));
    await assert.rejects(reports.summary(), isCode(code));
  }

  // 현재 요청의 401·403은 화면 전체 안내로 남기고, 그 밖의 실패는 구역 오류로 둔다 (#855 리뷰)
  for (const code of ["UNAUTHORIZED", "FORBIDDEN"] as const) {
    let section: ReportListLoad<SectionResult<string>> = { key: "", request: 0 };
    section = reportListLoad(section, { type: "start", key: `${week.from}:${week.to}:0` });
    section = reportListLoad(section, { type: "settle", request: section.request, result: sectionFailure(code) });
    assert.deepEqual(section.result, { state: "denied", code });
  }
  for (const code of ["REQUEST_FAILED", "INVALID_RESPONSE", ""]) assert.deepEqual(sectionFailure(code), { state: "error" });
});

test("#752-S3 실제 출처는 대기 첫 페이지의 앞 3건과 요약을 쓰고 오류 요약을 넘기지 않으며, 데모는 예시 값과 오류 요약을 유지한다", async () => {
  const { paths, metrics, reports } = fakeHttp((path) => path === "/admin/reports/summary"
    ? { pending: 3, resolved: 1, dismissed: 1, unclassified: 0, total: 5 }
    : { items: [reportItem(40), reportItem(39, { snapshotExpired: true, snapshotTitle: null }), reportItem(38), reportItem(37)], nextCursor: "37" });
  const source = createServerOverviewSource({ metrics, reports, today: () => "2026-12-05" });
  assert.equal((await source.summary()).pending, 3);
  const recent = await source.recentReports();
  assert.deepEqual(recent.map(({ reportId, snapshotExpired }) => [reportId, snapshotExpired]), [["40", false], ["39", true], ["38", false]]);
  assert.deepEqual(paths, ["/admin/reports/summary", "/admin/reports?status=PENDING"]);
  assert.equal(source.errors, undefined, "오류 카드·항목·패널을 접고 오류 요청을 하지 않는다");

  const demo = createPreviewOverviewSource(createAdminPreview().reports);
  assert.equal(demo.today(), PREVIEW_TODAY);
  assert.deepEqual(await demo.summary(), { pending: 3, resolved: 1, dismissed: 0, unclassified: 0, total: 4 });
  assert.deepEqual((await demo.recentReports()).map(({ reportId }) => reportId), ["1004", "1003", "1002"]);
  for (const period of [7, 30] as const) {
    const values = await demo.activation(activationRange(PREVIEW_TODAY, period));
    assert.deepEqual(values.map(({ signupCount, firstRecordCount }) => [signupCount, firstRecordCount]),
      previewDays(period).map(({ signups, firstRecords }) => [signups, firstRecords]), "데모 집계는 지금의 예시 값과 같다");
  }
  assert.equal(demo.errors?.(7).length, 4);

  // 운영 현황에서 고른 기간을 오류 상세가 이어받는다. 메뉴로 열거나 값이 다르면 7일이다 (#855 리뷰)
  assert.equal(errorPeriod("30"), 30);
  for (const value of ["7", null, "14"]) assert.equal(errorPeriod(value), 7);
});
