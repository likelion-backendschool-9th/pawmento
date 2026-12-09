import assert from "node:assert/strict";
import test from "node:test";
import { adminLoginDestination } from "../features/member/utils/adminLoginDestination.ts";
import { destinationAfterSocialLogin } from "../features/member/oauth.ts";
import { isAdminPath } from "../features/shell/utils/httpEntryRoute.ts";
import {
  createAdminPreview, createPreviewQuestion, createPreviewReportSource, previewMemberReportPage, getPreviewQuestionPage,
  lookupPreviewMember, parseQuestionSearch, previewDays, previewReportPage, reportCounts, resolvePreviewReport, updatePreviewQuestion,
  type QuestionListFilter,
} from "../features/admin/utils/adminPreviewData.ts";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import {
  formatReportTime, parseReportListSearch, previousCursor, rememberNext, reportListLoad, type CursorHistory, type ReportListLoad,
} from "../features/admin/utils/reportListState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

test("#645-S15 관리자 로그인은 허용된 초대 주소만 복원하고 반려동물 조회 없이 진입한다", async () => {
  const admin = { role: "ADMIN" } as const;
  for (const path of ["/welcome/join", "/family/join?code=example", "/admin/reports", "/admin/reports?status=RESOLVED&cursor=12"]) {
    assert.equal(adminLoginDestination(admin, path), path);
  }
  for (const path of ["/home", "/community", "//example.test", "/family/invite/sample_1", "/family/invite/../join", "/family/join/extra", "/family/invite/path%2Fother", "/admin/../home", "/admin/path%2Fother", "/administrator"]) {
    assert.equal(adminLoginDestination(admin, path), "/admin");
  }
  let petRequests = 0;
  const failedList = async () => {
    petRequests += 1;
    throw Error("반려동물 목록 오류");
  };
  assert.equal(await destinationAfterSocialLogin(failedList, "/home", admin), "/admin");
  assert.equal(await destinationAfterSocialLogin(failedList, "/welcome/join", admin), "/welcome/join");
  assert.equal(await destinationAfterSocialLogin(failedList, "/family/invite/sample_1", admin), "/admin");
  assert.equal(petRequests, 0);
  assert.equal(adminLoginDestination({ role: "USER" }, "/home"), null);
  assert.equal(adminLoginDestination({ role: "ADMIN", demo: true }, "/home"), null);
  assert.equal(await destinationAfterSocialLogin(async () => [], "/home", { role: "USER" }), "/welcome");
});

test("#645-S12 관리자 하위 경로만 관리자 진입 처리에 포함한다", () => {
  assert.equal(isAdminPath("/admin"), true);
  assert.equal(isAdminPath("/admin/reports/42"), true);
  assert.equal(isAdminPath("/admin/notices"), true);
  assert.equal(isAdminPath("/admin-preview"), false);
  assert.equal(isAdminPath("/administrator"), false);
});

test("#791-S2 예시 신고 처리·기각의 사유, 대상 상태와 집계를 반영한다", () => {
  const initial = createAdminPreview();
  const processed = resolvePreviewReport(initial.reports, "1004", "처리 완료", "검토 완료");
  const dismissed = resolvePreviewReport(processed, "1003", "기각", "조치 대상 아님");
  // 1004와 같은 글의 1000·990은 묶지 않았으므로 대기로 남고, 글 숨김은 같은 글 신고 모두에 보인다 (#1088)
  assert.deepEqual(reportCounts(dismissed), { "대기": 3, "처리 완료": 2, "기각": 1 });
  assert.deepEqual(processed.filter(({ id }) => id === "1000" || id === "990").map(({ status, targetStatus }) => [status, targetStatus]),
    [["대기", "숨김"], ["대기", "숨김"]]);
  assert.equal(processed[0].memo, "검토 완료");
  assert.equal(processed[0].targetStatus, "숨김");
  assert.equal(dismissed[1].memo, "조치 대상 아님");
  assert.equal(dismissed[1].targetStatus, "공개");
  assert.equal(resolvePreviewReport(processed, "1004", "기각", "다른 사유")[0].status, "처리 완료");
  assert.equal(resolvePreviewReport(initial.reports, "1002", "처리 완료", "대상 삭제 확인")[2].targetStatus, "삭제됨");
});

test("#645-S11 예시 신고를 초기화하고 두 기간의 공통 날짜 값을 유지한다", () => {
  assert.deepEqual(reportCounts(createAdminPreview().reports), { "대기": 5, "처리 완료": 1, "기각": 0 });
  assert.equal(createAdminPreview().reports[0].targetStatus, "공개");
  assert.deepEqual(previewDays(30).slice(-7), previewDays(7));
});

// (고침 #666) 쪽 번호 대신 상태별 커서로 나눈다
test("#791-S1 데모 신고 목록을 상태별로 페이지를 나누고 원문 만료와 빈 결과를 구분한다", () => {
  const { reports } = createAdminPreview();
  const first = previewReportPage(reports, { status: "PENDING", cursor: null });
  assert.deepEqual(first.items.map(({ reportId }) => reportId), ["1004", "1003"]);
  assert.equal(first.nextCursor, "1003");

  const second = previewReportPage(reports, { status: "PENDING", cursor: first.nextCursor });
  assert.deepEqual(second.items.map(({ reportId, snapshotTitle, snapshotExpired }) => [reportId, snapshotTitle, snapshotExpired]),
    [["1002", null, true], ["1000", "반복 광고 게시글", false]]);
  assert.equal(second.nextCursor, "1000");
  const third = previewReportPage(reports, { status: "PENDING", cursor: second.nextCursor });
  assert.deepEqual(third.items.map(({ reportId }) => reportId), ["990"]);
  assert.equal(third.nextCursor, null);
  assert.deepEqual(previewReportPage(reports, { status: "DISMISSED", cursor: null }), { items: [], nextCursor: null });
});

test("#794-S1 회원 ID와 정확한 닉네임·태그로만 회원을 찾고 형식 오류와 결과 없음을 구분한다", () => {
  const byId = lookupPreviewMember("  예시-101  ");
  assert.equal(byId.status, "found");
  assert.deepEqual(lookupPreviewMember("예시회원#0101"), byId);
  assert.deepEqual(lookupPreviewMember("101"), byId, "실제 API의 숫자 회원 ID로도 같은 회원을 찾는다");

  const sameName = lookupPreviewMember("예시회원#0102");
  assert.equal(sameName.status, "found");
  assert.equal(sameName.member.id, "예시-102");

  assert.equal(lookupPreviewMember("예시회원").status, "invalid");
  assert.equal(lookupPreviewMember("예시회원#101").status, "invalid");
  assert.equal(lookupPreviewMember("예시회원#9999").status, "missing");
  assert.equal(lookupPreviewMember("예시-999").status, "missing");
});

test("#794-S2 직접 소유 수와 관계별 신고를 표시하고 처리 메모 대신 처리 시각을 공유 데이터에서 읽는다 (고침 #748)", () => {
  const firstMember = lookupPreviewMember("예시-101");
  const secondMember = lookupPreviewMember("예시-102");
  assert.equal(firstMember.status, "found");
  assert.equal(secondMember.status, "found");
  assert.equal(firstMember.ownedPetCount, 1);
  assert.equal(secondMember.ownedPetCount, 0);

  let { reports } = createAdminPreview();
  reports = resolvePreviewReport(reports, "1004", "처리 완료", "공개 가능한 조치 사유");
  reports = resolvePreviewReport(reports, "1003", "기각", "이력 표에서 숨기는 사유");

  // 예시 신고 순서와 상관없이 실제 API처럼 신고 ID 내림차순 2건씩 커서로 나눈다 (#748-R3)
  const first = previewMemberReportPage(reports.toReversed(), { memberId: "예시-101", cursor: null });
  assert.deepEqual(first.items.map(({ reportId, relation, status }) => [reportId, relation, status]), [
    ["1004", "REPORTER", "RESOLVED"],
    ["1003", "TARGET_AUTHOR", "DISMISSED"],
  ]);
  assert.equal(first.nextCursor, "1003");
  assert.ok(first.items.every((item) => item.processedAt !== null && !("memo" in item)), "처리 메모 없이 처리 시각만 둔다");

  const second = previewMemberReportPage(reports, { memberId: "예시-101", cursor: first.nextCursor });
  assert.deepEqual(second.items.map(({ reportId }) => reportId), ["1001"]);
  assert.equal(second.nextCursor, null);
  assert.deepEqual(previewMemberReportPage(reports, { memberId: "예시-102", cursor: null }), { items: [], nextCursor: null });
  const pending = previewMemberReportPage(createAdminPreview().reports, { memberId: "예시-101", cursor: null });
  assert.equal(pending.items[0].processedAt, null, "대기 신고는 처리 시각이 없다");
});

test("#800-S1 질문 문구·모드·상태를 함께 검색해 페이지를 나누고 검색어 규칙을 실제 API와 맞춘다", () => {
  const { questions } = createAdminPreview();
  const filter: QuestionListFilter = { q: "오늘", mode: "일상", status: "활성" };
  const ids = (q: QuestionListFilter, page = 1) => getPreviewQuestionPage(questions, q, page).items.map(({ id }) => id);

  assert.deepEqual(ids(filter), [6, 3]);
  assert.deepEqual(getPreviewQuestionPage(questions, filter, 2), { page: 2, pageCount: 2, items: [questions[0]] });
  assert.deepEqual(ids({ ...filter, q: "없는 문구" }), []);
  assert.deepEqual(ids({ q: "best", mode: "전체", status: "전체" }), [6], "영문 대소문자를 구분하지 않는다");
  assert.deepEqual(ids({ q: "%", mode: "전체", status: "전체" }), [], "%는 와일드카드가 아닌 문자로 찾는다");

  assert.deepEqual(parseQuestionSearch("   "), { status: "valid", q: "" });
  assert.deepEqual(parseQuestionSearch(` ${"가".repeat(300)} `), { status: "valid", q: "가".repeat(300) });
  assert.equal(parseQuestionSearch("가".repeat(301)).status, "invalid");
});

test("#800-S2 등록한 정원 질문의 ID와 모드를 유지하며 문구 수정과 활성 전환을 버전에 맞춰 반영한다", () => {
  const created = createPreviewQuestion(createAdminPreview().questions, "정원", "  처음 만난 날의 날씨는 어땠나요?  ");
  assert.equal(created.status, "saved");
  assert.deepEqual([created.question.id, created.question.mode, created.question.text, created.question.enabled, created.question.version],
    [8, "정원", "처음 만난 날의 날씨는 어땠나요?", true, 0]);
  assert.equal(createPreviewQuestion(created.questions, "일상", "   ").status, "invalid");
  assert.equal(createPreviewQuestion(created.questions, "일상", "가".repeat(301)).status, "invalid");

  const edited = updatePreviewQuestion(created.questions, 8, 0, { text: "처음 만난 날은 어떤 하루였나요?" });
  assert.equal(edited.status, "saved");
  const disabled = updatePreviewQuestion(edited.questions, 8, 1, { enabled: false });
  assert.equal(disabled.status, "saved");
  const activeGarden: QuestionListFilter = { q: "", mode: "정원", status: "활성" };
  assert.equal(getPreviewQuestionPage(disabled.questions, activeGarden, 1).items.some(({ id }) => id === 8), false);

  const enabled = updatePreviewQuestion(disabled.questions, 8, 2, { enabled: true });
  assert.equal(enabled.status, "saved");
  const [restored] = getPreviewQuestionPage(enabled.questions, activeGarden, 1).items;
  assert.deepEqual([restored.id, restored.mode, restored.text, restored.enabled, restored.version],
    [8, "정원", "처음 만난 날은 어떤 하루였나요?", true, 3]);
  assert.equal(updatePreviewQuestion(enabled.questions, 8, 2, { text: "오래된 버전" }).status, "conflict");
});

// 관리자 신고 목록 API의 응답 DTO. 시나리오마다 필요한 칸만 바꾼다
const reportItem = (reportId: number, overrides: Record<string, unknown> = {}) => ({
  reportId, targetType: "POST", targetId: reportId + 100, status: "PENDING", reasonType: "SPAM",
  createdAt: "2026-12-05T15:30:00Z", snapshotTitle: `신고 ${reportId}`, snapshotExpired: false, targetState: "VISIBLE", ...overrides,
});

function reportHttp(respond: (path: string) => unknown) {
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

test("#666-S1 받은 커서를 그대로 보내고 이전은 방문 기록의 앞 커서, 기록이 없으면 첫 페이지로 간다", async () => {
  const pages: Record<string, unknown> = {
    "status=PENDING": { items: [reportItem(50), reportItem(49)], nextCursor: "49" },
    "status=PENDING&cursor=49": { items: [reportItem(48), reportItem(47)], nextCursor: 47 },
    "status=PENDING&cursor=47": { items: [reportItem(46)], nextCursor: null },
    "status=DISMISSED": { items: [], nextCursor: null },
  };
  const { paths, api } = reportHttp((path) => pages[path.replace("/admin/reports?", "")]);
  let history: CursorHistory = [null];
  let page = await api.list({ status: "PENDING", cursor: null });
  history = rememberNext(history, null, page.nextCursor!);
  page = await api.list({ status: "PENDING", cursor: "49" });
  history = rememberNext(history, "49", page.nextCursor!);
  const last = await api.list({ status: "PENDING", cursor: "47" });
  assert.equal(last.nextCursor, null, "마지막 페이지에서는 다음 버튼이 꺼진다");
  assert.deepEqual(paths, ["/admin/reports?status=PENDING", "/admin/reports?status=PENDING&cursor=49", "/admin/reports?status=PENDING&cursor=47"]);

  assert.equal(previousCursor(history, "47"), "49");
  // 브라우저 뒤로 가기로 둘째 페이지에 온 뒤의 ‘이전’은 기록에서 현재 커서를 찾아 첫 페이지로 간다
  assert.equal(previousCursor(history, "49"), null);
  // 새로고침으로 기록이 비면 ‘첫 페이지로’를 보인다
  assert.equal(previousCursor([null], "47"), undefined);
  assert.deepEqual(rememberNext(history, "49", "40"), [null, "49", "40"], "중간에서 다음으로 가면 뒤 기록을 버린다");
  assert.deepEqual(await api.list({ status: "DISMISSED", cursor: null }), { items: [], nextCursor: null });

  // 주소는 상태가 없으면 대기이고, 형식에 맞지 않는 상태·커서는 null이라 화면이 대기 첫 페이지로 바꾼다
  assert.deepEqual(parseReportListSearch(new URLSearchParams("")), { status: "PENDING", cursor: null });
  assert.deepEqual(parseReportListSearch(new URLSearchParams("status=RESOLVED&cursor=12")), { status: "RESOLVED", cursor: "12" });
  for (const search of ["status=ALL", "cursor=0", "cursor=abc", "cursor=-1", "cursor=9223372036854775808"]) {
    assert.equal(parseReportListSearch(new URLSearchParams(search)), null, search);
  }
});

test("#666-S2 만료 여부와 대상 상태를 그대로 옮기고 한국 시간으로 보이며 일시 오류와 잘못된 응답을 구분한다", async () => {
  let fail = true;
  const { paths, api } = reportHttp(() => {
    if (fail) { fail = false; return new ApiError(503, "UNAVAILABLE", "잠시 후 다시 시도해 주세요."); }
    return {
      items: [
        reportItem(9, { targetState: "DELETED", snapshotTitle: "삭제된 글의 제목" }),
        reportItem(8, { snapshotExpired: true, snapshotTitle: null, targetState: "MISSING", reasonType: "PRIVACY" }),
      ],
      nextCursor: null,
    };
  });
  await assert.rejects(api.list({ status: "PENDING", cursor: "10" }), (error: unknown) =>
    error instanceof ApplicationError && error.code === "REQUEST_FAILED");
  const page = await api.list({ status: "PENDING", cursor: "10" });
  assert.deepEqual(paths, ["/admin/reports?status=PENDING&cursor=10", "/admin/reports?status=PENDING&cursor=10"], "다시 시도는 같은 상태와 커서로 조회한다");
  assert.deepEqual(page.items.map(({ reportId, snapshotTitle, snapshotExpired, targetState }) =>
    [reportId, snapshotTitle, snapshotExpired, targetState]), [["9", "삭제된 글의 제목", false, "DELETED"], ["8", null, true, "MISSING"]]);
  assert.equal(formatReportTime("2026-12-05T15:30:00Z"), "2026.12.06 00:30");

  // 대기 → 처리 완료 → 대기로 돌아와도 이번 응답 전에는 이전 대기 행·커서를 보이지 않고, 이전 요청의 늦은 응답은 버린다
  let load: ReportListLoad<string> = { key: "", request: 0 };
  load = reportListLoad(load, { type: "start", key: "PENDING::0" });
  const firstPending = load.request;
  load = reportListLoad(load, { type: "settle", request: firstPending, result: "이전 대기 행" });
  assert.equal(load.result, "이전 대기 행");
  load = reportListLoad(load, { type: "start", key: "RESOLVED::0" });
  const resolved = load.request;
  load = reportListLoad(load, { type: "start", key: "PENDING::0" });
  assert.equal(load.result, undefined, "같은 조건으로 돌아오면 조회 중");
  load = reportListLoad(load, { type: "settle", request: resolved, result: "처리 완료 행" });
  load = reportListLoad(load, { type: "settle", request: firstPending, result: "이전 대기 행" });
  assert.equal(load.result, undefined, "이전 요청의 늦은 응답은 버림");
  load = reportListLoad(load, { type: "settle", request: load.request, result: "새 대기 행" });
  assert.equal(load.result, "새 대기 행");

  for (const broken of [
    { items: [reportItem(1, { status: "UNKNOWN" })], nextCursor: null },
    { items: [reportItem(1, { snapshotExpired: true })], nextCursor: null },
    { items: [], nextCursor: "0" },
  ]) {
    await assert.rejects(reportHttp(() => broken).api.list({ status: "PENDING", cursor: null }), (error: unknown) =>
      error instanceof ApplicationError && error.code === "INVALID_RESPONSE");
  }
});

test("#666-S3 401은 로그인, 403은 권한 오류로 구분하고 데모는 업무 API 없이 같은 커서로 이동한다", async () => {
  for (const [status, code] of [[401, "UNAUTHORIZED"], [403, "FORBIDDEN"]] as const) {
    const { api } = reportHttp(() => new ApiError(status, "ERROR", "거부"));
    await assert.rejects(api.list({ status: "PENDING", cursor: null }), (error: unknown) =>
      error instanceof ApplicationError && error.code === code);
  }
  const demo = createPreviewReportSource(createAdminPreview().reports);
  const first = await demo.list({ status: "PENDING", cursor: null });
  const second = await demo.list({ status: "PENDING", cursor: first.nextCursor });
  assert.deepEqual([...first.items, ...second.items].map(({ reportId }) => reportId), ["1004", "1003", "1002", "1000"]);
  assert.deepEqual((await demo.list({ status: "RESOLVED", cursor: null })).items.map(({ reportId }) => reportId), ["1001"]);
});
