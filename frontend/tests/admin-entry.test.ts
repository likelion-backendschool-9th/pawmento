import assert from "node:assert/strict";
import test from "node:test";
import { adminLoginDestination } from "../features/member/utils/adminLoginDestination.ts";
import { destinationAfterSocialLogin } from "../features/member/oauth.ts";
import { isAdminPath } from "../features/shell/utils/httpEntryRoute.ts";
import {
  createAdminPreview, createPreviewQuestion, getPreviewMemberHistoryPage, getPreviewQuestionPage, getPreviewReportPage,
  lookupPreviewMember, parseQuestionSearch, previewDays, reportCounts, resolvePreviewReport, updatePreviewQuestion,
  type QuestionListFilter,
} from "../features/admin/utils/adminPreviewData.ts";

test("#645-S15 관리자 로그인은 허용된 초대 주소만 복원하고 반려동물 조회 없이 진입한다", async () => {
  const admin = { role: "ADMIN" } as const;
  for (const path of ["/welcome/join", "/family/join?code=example"]) {
    assert.equal(adminLoginDestination(admin, path), path);
  }
  for (const path of ["/home", "/community", "//example.test", "/family/invite/sample_1", "/family/invite/../join", "/family/join/extra", "/family/invite/path%2Fother"]) {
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
  const processed = resolvePreviewReport(initial.reports, "보고-001", "처리 완료", "검토 완료");
  const dismissed = resolvePreviewReport(processed, "보고-002", "기각", "조치 대상 아님");
  assert.deepEqual(reportCounts(dismissed), { "대기": 1, "처리 완료": 2, "기각": 1 });
  assert.equal(processed[0].memo, "검토 완료");
  assert.equal(processed[0].targetStatus, "숨김");
  assert.equal(dismissed[1].memo, "조치 대상 아님");
  assert.equal(dismissed[1].targetStatus, "공개");
  assert.equal(resolvePreviewReport(processed, "보고-001", "기각", "다른 사유")[0].status, "처리 완료");
  assert.equal(resolvePreviewReport(initial.reports, "보고-003", "처리 완료", "대상 삭제 확인")[2].targetStatus, "삭제됨");
});

test("#645-S11 예시 신고를 초기화하고 두 기간의 공통 날짜 값을 유지한다", () => {
  assert.deepEqual(reportCounts(createAdminPreview().reports), { "대기": 3, "처리 완료": 1, "기각": 0 });
  assert.equal(createAdminPreview().reports[0].targetStatus, "공개");
  assert.deepEqual(previewDays(30).slice(-7), previewDays(7));
});

test("#791-S1 데모 신고 목록을 상태별로 페이지를 나누고 원문 만료와 빈 결과를 구분한다", () => {
  const { reports } = createAdminPreview();
  const first = getPreviewReportPage(reports, "대기", 1);
  assert.deepEqual(first.items.map(({ id }) => id), ["보고-001", "보고-002"]);
  assert.equal(first.pageCount, 2);

  const second = getPreviewReportPage(reports, "대기", 99);
  assert.equal(second.page, 2);
  assert.deepEqual(second.items.map(({ id, snapshot }) => [id, snapshot]), [["보고-003", null]]);
  assert.deepEqual(getPreviewReportPage(reports, "기각", 2), { page: 1, pageCount: 1, items: [] });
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

test("#794-S2 직접 소유 수와 관계별 신고를 표시하고 허용된 조치만 공유 데이터에서 읽는다", () => {
  const firstMember = lookupPreviewMember("예시-101");
  const secondMember = lookupPreviewMember("예시-102");
  assert.equal(firstMember.status, "found");
  assert.equal(secondMember.status, "found");
  assert.equal(firstMember.ownedPetCount, 1);
  assert.equal(secondMember.ownedPetCount, 0);

  let { reports } = createAdminPreview();
  reports = resolvePreviewReport(reports, "보고-001", "처리 완료", "공개 가능한 조치 사유");
  reports = resolvePreviewReport(reports, "보고-002", "기각", "이력 표에서 숨기는 사유");

  const first = getPreviewMemberHistoryPage(firstMember.member, reports.toReversed(), 1);
  assert.equal(first.pageCount, 2);
  assert.deepEqual(first.items.map(({ id, role, status, memo }) => [id, role, status, memo]), [
    ["보고-001", "신고자", "처리 완료", "공개 가능한 조치 사유"],
    ["보고-002", "신고 대상 작성자", "기각", undefined],
  ]);

  const second = getPreviewMemberHistoryPage(firstMember.member, reports, 2);
  assert.deepEqual(second.items.map(({ id }) => id), ["보고-004"]);
  assert.deepEqual(getPreviewMemberHistoryPage(secondMember.member, reports, 2), { page: 1, pageCount: 1, items: [] });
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
