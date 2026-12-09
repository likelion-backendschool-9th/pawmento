import assert from "node:assert/strict";
import test from "node:test";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import { createPreviewMemberSource } from "../features/admin/api/adminMemberSource.ts";
import type { AdminReportDetailItem } from "../features/admin/types/adminReport.ts";
import {
  createAdminPreview, createPreviewReportSource, lookupPreviewMember, resolvePreviewReport,
} from "../features/admin/utils/adminPreviewData.ts";
import {
  parseReportDetailId, reportCategoryLabel, reportDetailFailure, reportTargetNotices,
} from "../features/admin/utils/reportDetailState.ts";
import { formatReportTime, reportListLoad, type ReportListLoad } from "../features/admin/utils/reportListState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const detailDto = (overrides: Record<string, unknown> = {}) => ({
  reportId: 101, targetType: "POST", targetId: 7, reporterId: 12, authorId: 3,
  status: "PENDING", reasonType: "OTHER", reasonDetail: "광고 링크가 반복돼요",
  createdAt: "2026-12-05T05:00:00Z", version: 0, snapshotExpired: false,
  snapshot: { title: "신고 당시 제목", body: "신고 당시 본문", categoryCode: "LIFE", targetVersion: 2, images: [] },
  targetState: "VISIBLE", targetVersion: 4, processedBy: null, processedAt: null, resolutionNote: null,
  ...overrides,
});

function detailHttp(respond: (path: string) => unknown) {
  const paths: string[] = [];
  const http = {
    get: async (path: string) => {
      paths.push(path);
      const result = respond(path);
      if (result instanceof Error) throw result;
      return result;
    },
  } as unknown as ApiClient;
  return { paths, api: createAdminReportApi(http) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return cause instanceof ApplicationError ? cause.code : "unknown";
  }
  assert.fail("요청이 실패해야 한다");
};

test("#745-S1 주소의 신고 ID가 양의 Long일 때만 상세를 한 번 조회하고, 아니면 요청 없이 report를 뺀다", async () => {
  assert.equal(parseReportDetailId(null), null, "report가 없으면 목록만 보인다");
  assert.equal(parseReportDetailId("101"), "101");
  assert.equal(parseReportDetailId("9223372036854775807"), "9223372036854775807");
  for (const value of ["abc", "0", "-1", "01", "1.5", "9223372036854775808", ""]) {
    assert.equal(parseReportDetailId(value), "invalid", value);
  }
  const { paths, api } = detailHttp(() => detailDto());
  const detail = await api.detail("101");
  assert.deepEqual(paths, ["/admin/reports/101"]);
  assert.equal(detail.reportId, "101");
});

test("#745-S2 접수 당시 글과 현재 글을 구분하고, 버전 안내는 두 버전이 모두 있을 때만, ‘수정됐어요’ 없이 보인다", async () => {
  const cases: Record<string, unknown> = {
    "/admin/reports/1": detailDto({ reportId: 1 }),
    "/admin/reports/2": detailDto({
      reportId: 2, reasonType: "SPAM", reasonDetail: "광고예요", targetState: "HIDDEN",
      snapshot: { title: null, body: "숨긴 글 본문", categoryCode: "UNKNOWN_CODE", targetVersion: 3, images: [] },
    }),
    "/admin/reports/3": detailDto({ reportId: 3, targetState: "DELETED", targetVersion: 5 }),
    "/admin/reports/4": detailDto({ reportId: 4, targetState: "MISSING", targetVersion: null }),
    "/admin/reports/5": detailDto({ reportId: 5, snapshotExpired: true, snapshot: null, reasonDetail: null, targetVersion: 5 }),
  };
  const { api } = detailHttp((path) => cases[path]);
  const [visible, hidden, deleted, missing, expired] = await Promise.all(["1", "2", "3", "4", "5"].map((id) => api.detail(id)));

  assert.deepEqual([visible.reporterId, visible.authorId, visible.reasonDetail], ["12", "3", "광고 링크가 반복돼요"]);
  assert.deepEqual(visible.snapshot, { title: "신고 당시 제목", body: "신고 당시 본문", categoryCode: "LIFE", targetVersion: 2, images: [] });
  assert.equal(reportCategoryLabel(visible.snapshot!.categoryCode), "반려 생활");
  assert.deepEqual(reportTargetNotices(visible), ["접수 당시와 현재 글 버전이 달라요"]);
  assert.equal(formatReportTime(visible.createdAt), "2026.12.05 14:00");

  // ‘기타’가 아닌 사유도 사유 상세를 그대로 옮긴다. 숨김은 숨김 안내와 버전 차이를 함께 보인다
  assert.deepEqual([hidden.reasonType, hidden.reasonDetail], ["SPAM", "광고예요"]);
  assert.deepEqual(reportTargetNotices(hidden), ["숨김 처리된 글이에요", "접수 당시와 현재 글 버전이 달라요"]);
  assert.equal(hidden.snapshot!.title, null, "제목이 null이면 화면은 ‘제목 없음’을 보인다");
  assert.equal(reportCategoryLabel(hidden.snapshot!.categoryCode), "UNKNOWN_CODE", "모르는 카테고리 코드는 그대로 보인다");

  assert.deepEqual(reportTargetNotices(deleted), ["작성자가 삭제한 글이에요"]);
  assert.deepEqual(reportTargetNotices(missing), ["글을 찾을 수 없어요"]);
  assert.equal(missing.targetVersion, null, "찾을 수 없는 글은 현재 버전 칸이 없다");
  // 만료된 공개 글은 현재 상태·버전과 만료만 보이고 비교하지 않는다
  assert.deepEqual([expired.snapshotExpired, expired.snapshot, expired.targetState, expired.targetVersion], [true, null, "VISIBLE", 5]);
  assert.deepEqual(reportTargetNotices(expired), []);

  for (const detail of [visible, hidden, deleted, missing, expired]) {
    assert.ok(reportTargetNotices(detail).every((notice) => !notice.includes("수정")), "‘글이 수정됐어요’라고 쓰지 않는다");
    assert.equal(detail.processedAt, null, "처리 정보 칸은 보이지 않는다");
  }
  assert.deepEqual(reportTargetNotices({ ...visible, targetVersion: 2 }), [], "버전이 같으면 안내하지 않는다");
});

test("#745-S3 404·일시 오류·모양이 다른 응답·401·403을 구분하고, 다시 시도는 같은 신고를 조회하며 늦은 응답은 버린다", async () => {
  assert.equal(await codeOf(detailHttp(() => new ApiError(404, "NOT_FOUND", "없음")).api.detail("9")), "NOT_FOUND");
  assert.equal(await codeOf(detailHttp(() => new ApiError(401, "UNAUTHORIZED", "")).api.detail("9")), "UNAUTHORIZED");
  assert.equal(await codeOf(detailHttp(() => new ApiError(403, "FORBIDDEN", "")).api.detail("9")), "FORBIDDEN");
  for (const [code, failure] of [
    ["NOT_FOUND", "missing"], ["UNAUTHORIZED", "unauthorized"], ["FORBIDDEN", "forbidden"],
    ["REQUEST_FAILED", "error"], ["INVALID_RESPONSE", "error"],
  ] as const) {
    assert.equal(reportDetailFailure(new ApplicationError(code, "")), failure, code);
  }

  let fail = true;
  const { paths, api } = detailHttp(() => {
    if (fail) { fail = false; return new ApiError(503, "UNAVAILABLE", "잠시 후"); }
    return detailDto();
  });
  assert.equal(await codeOf(api.detail("101")), "REQUEST_FAILED");
  await api.detail("101");
  assert.deepEqual(paths, ["/admin/reports/101", "/admin/reports/101"], "다시 시도는 같은 신고를 조회한다");

  for (const broken of [
    detailDto({ status: "UNKNOWN" }),
    detailDto({ reasonType: "UNKNOWN" }),
    detailDto({ targetState: "UNKNOWN" }),
    detailDto({ snapshotExpired: true }),
    detailDto({ snapshot: null }),
    detailDto({ reporterId: "12" }),
    detailDto({ targetState: "MISSING" }),
    detailDto({ targetVersion: null }),
    detailDto({ processedAt: "2026-12-08T01:00:00Z" }),
    detailDto({ reportId: 102 }),
    null,
  ]) {
    assert.equal(await codeOf(detailHttp(() => broken).api.detail("101")), "INVALID_RESPONSE", JSON.stringify(broken));
  }
  const processed = await detailHttp(() => detailDto({
    status: "RESOLVED", processedBy: 1, processedAt: "2026-12-08T01:00:00Z", resolutionNote: "광고 글 확인",
  })).api.detail("101");
  assert.deepEqual([processed.processedBy, processed.resolutionNote], ["1", "광고 글 확인"]);

  // 101의 응답이 늦는 사이 다시 조회하면 이전 번호의 응답은 버린다
  let load: ReportListLoad<string> = { key: "", request: 0 };
  load = reportListLoad(load, { type: "start", key: "0" });
  const late = load.request;
  load = reportListLoad(load, { type: "start", key: "1" });
  load = reportListLoad(load, { type: "settle", request: late, result: "101 상세" });
  assert.equal(load.result, undefined);
  load = reportListLoad(load, { type: "settle", request: load.request, result: "102 상세" });
  assert.equal(load.result, "102 상세");
});

test("#745-S4 데모 상세는 예시 신고를 상세 모양으로 보이고, 기각하면 처리 정보에 메모가 보인다", async () => {
  let { reports } = createAdminPreview();
  const source = createPreviewReportSource(reports);
  const changed = await source.detail("1004");
  assert.deepEqual([changed.targetState, changed.snapshot?.targetVersion, changed.targetVersion], ["VISIBLE", 2, 4]);
  assert.deepEqual(reportTargetNotices(changed), ["접수 당시와 현재 글 버전이 달라요"]);
  const hidden = await source.detail("1001");
  assert.deepEqual(reportTargetNotices(hidden), ["숨김 처리된 글이에요", "접수 당시와 현재 글 버전이 달라요"]);
  assert.deepEqual([hidden.reasonType, hidden.reasonDetail], ["SPAM", "광고예요"]);
  const expired = await source.detail("1002");
  assert.deepEqual([expired.snapshotExpired, expired.snapshot, expired.reasonDetail], [true, null, null]);
  assert.equal(await codeOf(source.detail("999")), "NOT_FOUND");

  const pending = await source.detail("1003");
  assert.equal(pending.processedAt, null);
  reports = resolvePreviewReport(reports, "1003", "기각", "조치 대상 아님");
  const dismissed = await createPreviewReportSource(reports).detail("1003");
  assert.equal(dismissed.status, "DISMISSED");
  assert.equal(dismissed.resolutionNote, "조치 대상 아님");
  assert.ok(dismissed.processedAt !== null && dismissed.processedBy !== null);
  // 공개 글을 숨기면 실제 숨김처럼 버전이 오른다
  const resolved = await createPreviewReportSource(resolvePreviewReport(reports, "1004", "처리 완료", "광고 확인")).detail("1004");
  assert.deepEqual([resolved.targetState, resolved.targetVersion], ["HIDDEN", 5]);
});

test("#745-S5 신고의 회원 ID로 회원 조회를 바로 열 수 있다. 실제는 숫자 회원 ID, 데모는 데모 회원 조회에서 열리는 ID다", async () => {
  const real: AdminReportDetailItem = await detailHttp(() => detailDto()).api.detail("101");
  assert.deepEqual([real.reporterId, real.authorId], ["12", "3"], "회원 조회에 { memberId: \"3\" }으로 넘길 수 있는 문자열이다");

  const demo = await createPreviewReportSource(createAdminPreview().reports).detail("1003");
  const members = createPreviewMemberSource();
  const query = members.parse(demo.authorId);
  assert.ok(query, "데모 회원 ID는 데모 회원 조회 형식이다");
  assert.equal((await members.lookup(query)).memberId, "예시-101");
  assert.equal(lookupPreviewMember(demo.reporterId).status, "found");
});
