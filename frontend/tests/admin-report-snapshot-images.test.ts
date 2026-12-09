import assert from "node:assert/strict";
import test from "node:test";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import { createAdminPreview, createPreviewReportSource } from "../features/admin/utils/adminPreviewData.ts";
import { reportDetailFailure, reportSnapshotImageSlots } from "../features/admin/utils/reportDetailState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import type { ApiClient } from "../lib/http/apiClient.ts";

const image = (reportId: number, assetId: number) => {
  const path = `/api/v1/admin/reports/${reportId}/images/${assetId}`;
  return { assetId, contentUrl: `${path}/content`, thumbnailUrl: `${path}/thumbnail` };
};

const detailDto = (images: unknown, reportId = 101) => ({
  reportId, targetType: "POST", targetId: 7, reporterId: 12, authorId: 3,
  status: "PENDING", reasonType: "OTHER", reasonDetail: null,
  createdAt: "2026-12-05T05:00:00Z", version: 0, snapshotExpired: false,
  snapshot: { title: "신고 당시 제목", body: "신고 당시 본문", categoryCode: "LIFE", targetVersion: 2, images },
  targetState: "VISIBLE", targetVersion: 2, processedBy: null, processedAt: null, resolutionNote: null,
});

function apiReturning(dto: unknown) {
  const paths: string[] = [];
  const http = { get: async (path: string) => { paths.push(path); return dto; } } as unknown as ApiClient;
  return { paths, api: createAdminReportApi(http) };
}

const failureOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    assert.ok(cause instanceof ApplicationError);
    return reportDetailFailure(cause);
  }
  assert.fail("상세가 실패해야 한다");
};

test("#865-S1 상세는 신고 당시 이미지를 순서대로 받고, 이미지가 없는 신고는 빈 목록이다", async () => {
  const detail = await apiReturning(detailDto([image(101, 12), image(101, 11)])).api.detail("101");
  assert.deepEqual(detail.snapshot?.images, [
    { assetId: "12", contentUrl: "/api/v1/admin/reports/101/images/12/content", thumbnailUrl: "/api/v1/admin/reports/101/images/12/thumbnail" },
    { assetId: "11", contentUrl: "/api/v1/admin/reports/101/images/11/content", thumbnailUrl: "/api/v1/admin/reports/101/images/11/thumbnail" },
  ], "서버가 준 순서를 바꾸지 않는다");
  const empty = await apiReturning(detailDto([], 102)).api.detail("102");
  assert.deepEqual(empty.snapshot?.images, []);
  assert.deepEqual(reportSnapshotImageSlots(empty.snapshot!.images, new Set()), [], "이미지 영역을 보이지 않는다");
});

test("#865-S6 불러오지 못한 이미지만 안내로 바꾸고, 모양이 다르거나 다른 신고의 주소면 상세 전체가 일시 오류다", async () => {
  const detail = await apiReturning(detailDto([image(101, 11), image(101, 12), image(101, 13)])).api.detail("101");
  const images = detail.snapshot!.images;
  const slots = reportSnapshotImageSlots(images, new Set([images[1].thumbnailUrl]));
  assert.deepEqual(slots.map(({ alt, thumbnailUrl }) => [alt, thumbnailUrl]), [
    ["신고 당시 이미지 1", images[0].thumbnailUrl], ["신고 당시 이미지 2", null], ["신고 당시 이미지 3", images[2].thumbnailUrl],
  ], "둘째만 안내로 바뀐다");
  // 썸네일만 404여도 원본은 /content에서 읽히므로 모든 자리가 원본 주소를 유지한다 (#865 가정, PR #1038 리뷰)
  assert.deepEqual(slots.map(({ contentUrl }) => contentUrl), images.map(({ contentUrl }) => contentUrl));

  const other = image(102, 11);
  for (const broken of [
    null,
    "[]",
    { length: 0 },
    [null],
    [{ ...image(101, 11), assetId: 0 }],
    [{ ...image(101, 11), assetId: "11" }],
    [other],
    [{ ...image(101, 11), contentUrl: other.contentUrl }],
    [{ ...image(101, 11), thumbnailUrl: image(101, 12).thumbnailUrl }],
    [{ ...image(101, 11), contentUrl: "https://example.com/api/v1/admin/reports/101/images/11/content" }],
    [{ ...image(101, 11), thumbnailUrl: null }],
  ]) {
    assert.equal(await failureOf(apiReturning(detailDto(broken)).api.detail("101")), "error", JSON.stringify(broken));
  }
  const missingField = detailDto([]);
  delete (missingField.snapshot as { images?: unknown }).images;
  assert.equal(await failureOf(apiReturning(missingField).api.detail("101")), "error", "images가 없으면 모양이 다른 응답이다");
});

test("#865-S6 데모 상세는 예시 신고 한 건에 예시 이미지 두 장을 보이고 업무 API를 부르지 않는다", async () => {
  const source = createPreviewReportSource(createAdminPreview().reports);
  const withImages = await source.detail("1004");
  assert.deepEqual(withImages.snapshot?.images.map(({ thumbnailUrl }) => thumbnailUrl), ["/images/walk.jpg", "/images/afternoon.jpg"]);
  assert.ok(withImages.snapshot!.images.every(({ contentUrl }) => !contentUrl.startsWith("/api/")), "업무 API 경로를 쓰지 않는다");
  assert.deepEqual((await source.detail("1003")).snapshot?.images, []);
  assert.equal((await source.detail("1002")).snapshot, null, "보관본이 정리된 신고는 이미지가 없다");
});
