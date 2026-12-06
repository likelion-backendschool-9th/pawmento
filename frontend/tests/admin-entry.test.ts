import assert from "node:assert/strict";
import test from "node:test";
import { adminLoginDestination } from "../features/member/utils/adminLoginDestination.ts";
import { destinationAfterSocialLogin } from "../features/member/oauth.ts";
import { isAdminPath } from "../features/shell/utils/httpEntryRoute.ts";
import { createAdminPreview, previewDays, reportCounts, resolvePreviewReport } from "../features/admin/utils/adminPreviewData.ts";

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

test("#645-S11 예시 신고 처리와 초기화가 집계에 반영되고 공통 날짜의 값이 유지된다", () => {
  const initial = createAdminPreview();
  const updated = resolvePreviewReport(initial.reports, initial.reports[0].id, "처리 완료", "검토 완료");
  assert.equal(reportCounts(updated)["대기"], 1);
  assert.equal(updated[0].memo, "검토 완료");
  assert.equal(resolvePreviewReport(updated, updated[0].id, "기각", "다른 사유")[0].status, "처리 완료");
  assert.equal(reportCounts(createAdminPreview().reports)["대기"], 2);
  assert.deepEqual(previewDays(30).slice(-7), previewDays(7));
});
