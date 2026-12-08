import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminReportDecision, AdminReportDetailItem, AdminReportResolution } from "../types/adminReport.ts";

export const REPORT_NOTE_MAX = 500;
export const REPORT_NOTE_ERROR = "처리 메모는 1~500자로 입력해 주세요.";

export const reportResolutionLabels: Record<AdminReportResolution, string> = { RESOLVED: "게시글 숨김", DISMISSED: "기각" };

// 앞뒤 공백을 지운 메모가 1~500자일 때만 요청을 만든다. 아니면 null이고 화면은 요청하지 않는다 (#746-R1)
export function reportDecision(
  detail: AdminReportDetailItem, resolution: AdminReportResolution, note: string,
): AdminReportDecision | null {
  const trimmed = note.trim();
  if (!trimmed || trimmed.length > REPORT_NOTE_MAX) return null;
  return { resolution, version: detail.version, targetVersion: detail.targetVersion, note: trimmed };
}

// 공개 글만 숨기고 나머지는 신고만 처리한다 (#92-S3). ‘게시글 숨김’ 옆 안내
export const hidesOnlyReport = (detail: AdminReportDetailItem) => detail.targetState !== "VISIBLE";

// 저장 응답이 처리된 상세일 때만 화면에 쓴다. 아직 대기면 저장 결과를 확인하지 못한 것이다 (#746-R2)
export const isDecided = (detail: AdminReportDetailItem) => detail.status !== "PENDING";

export const REPORT_CONFLICT_MESSAGE = "이미 처리됐거나 다른 관리자가 먼저 바꾼 신고예요. 다시 불러와 주세요.";

/**
 * 저장 실패를 화면 동작으로 가른다 (#746-R3).
 * conflict: 409 안내와 ‘최신 불러오기’, 입력 유지. recheck: 403이라 상세를 다시 조회해 권한 회수인지 가른다.
 * unauthorized: 상세와 입력을 비우고 로그인 안내. unconfirmed: 응답 모양이 달라 상세를 다시 조회한다.
 * message: 문구를 처리 영역에 보이고 입력 유지
 */
export type ReportDecideFailure =
  | { kind: "conflict"; message: string }
  | { kind: "recheck"; message: string }
  | { kind: "unauthorized" }
  | { kind: "unconfirmed" }
  | { kind: "message"; message: string };

export function reportDecideFailure(cause: unknown): ReportDecideFailure {
  const code = cause instanceof ApplicationError ? cause.code : "";
  const message = cause instanceof Error ? cause.message : "";
  if (code === "CONFLICT") return { kind: "conflict", message: REPORT_CONFLICT_MESSAGE };
  if (code === "FORBIDDEN") return { kind: "recheck", message };
  if (code === "UNAUTHORIZED") return { kind: "unauthorized" };
  if (code === "INVALID_RESPONSE") return { kind: "unconfirmed" };
  if (code === "VALIDATION" && message) return { kind: "message", message };
  if (code === "NOT_FOUND") return { kind: "message", message: "해당 신고를 찾을 수 없어요." };
  return { kind: "message", message: "일시적으로 저장하지 못했어요. 다시 시도해 주세요." };
}
