import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { categories } from "../../community/utils/categories.ts";
import { isReportCursor } from "../api/adminReportApi.ts";
import type { AdminReportDetailItem, AdminReportSnapshotImage } from "../types/adminReport.ts";

// 주소의 `report`를 읽는다. 없으면 null, 양의 Long 문자열이 아니면 "invalid"이고 화면은 요청 없이 `report`를 뺀다 (#745-R1)
export function parseReportDetailId(value: string | null): string | null | "invalid" {
  if (value === null) return null;
  return isReportCursor(value) ? value : "invalid";
}

export type ReportDetailFailure = "missing" | "error" | "unauthorized" | "forbidden";

// 404는 없는 신고, 401·403은 로그인·권한, 그 밖(모양이 다른 응답 포함)은 일시 오류다 (#745-R3)
export function reportDetailFailure(cause: unknown): ReportDetailFailure {
  const code = cause instanceof ApplicationError ? cause.code : "";
  return code === "NOT_FOUND" ? "missing" : code === "UNAUTHORIZED" ? "unauthorized"
    : code === "FORBIDDEN" ? "forbidden" : "error";
}

// 카테고리 이름은 커뮤니티 이름을 쓰고, 모르는 코드는 코드를 그대로 보인다 (#745-R2)
export function reportCategoryLabel(code: string | null) {
  if (code === null) return null;
  return (categories as Record<string, string>)[code] ?? code;
}

// 현재 글 상태 안내 (#745-R2). 버전은 작성자 수정뿐 아니라 신고 처리용 숨김에서도 오르므로
// ‘수정됐어요’라고 쓰지 않고, 접수 당시 버전과 현재 버전이 모두 있을 때만 비교한다
export function reportTargetNotices({ targetState, targetVersion, snapshot }: AdminReportDetailItem): string[] {
  const notices: string[] = [];
  if (targetState === "HIDDEN") notices.push("숨김 처리된 글이에요");
  if ((targetState === "VISIBLE" || targetState === "HIDDEN") && snapshot && targetVersion !== null
    && snapshot.targetVersion !== targetVersion) notices.push("접수 당시와 현재 글 버전이 달라요");
  if (targetState === "DELETED") notices.push("작성자가 삭제한 글이에요");
  if (targetState === "MISSING") notices.push("글을 찾을 수 없어요");
  return notices;
}

export type ReportSnapshotImageSlot =
  | { kind: "image"; key: string; alt: string; contentUrl: string; thumbnailUrl: string }
  | { kind: "unavailable"; key: string; alt: string };

// 신고 당시 이미지를 순서대로 자리로 바꾼다 (#865-R3). 불러오지 못한 썸네일은 그 자리만 안내로 바꾸고 나머지는 그대로 둔다
export function reportSnapshotImageSlots(
  images: AdminReportSnapshotImage[], failed: ReadonlySet<string>,
): ReportSnapshotImageSlot[] {
  return images.map(({ assetId, contentUrl, thumbnailUrl }, index) => {
    const key = `${index}-${assetId}`;
    const alt = `신고 당시 이미지 ${index + 1}`;
    return failed.has(thumbnailUrl) ? { kind: "unavailable", key, alt } : { kind: "image", key, alt, contentUrl, thumbnailUrl };
  });
}
