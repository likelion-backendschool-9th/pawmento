import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminReportDecision, AdminReportDetailItem, AdminReportResolution } from "../types/adminReport.ts";

export const REPORT_NOTE_MAX = 500;
export const REPORT_NOTE_ERROR = "처리 메모는 1~500자로 입력해 주세요.";

export const reportResolutionLabels: Record<AdminReportResolution, string> = { RESOLVED: "게시글 숨김", DISMISSED: "기각" };

// 묶어 처리할 수 있는 같은 글 대기 신고 (#1088-R4). 내가 신고한 것은 처리할 수 없어(#92-R3) 묶지 않고 따로 센다
export function reportBundle({ samePending }: AdminReportDetailItem) {
  const others = (samePending ?? []).filter(({ mine }) => !mine);
  return {
    others,
    otherVersionCount: others.filter(({ sameVersion }) => !sameVersion).length,
    mineCount: (samePending ?? []).length - others.length,
  };
}

// 체크박스 문구 (#1088-R4). 다른 버전 신고가 섞여 있으면 그 수를 덧붙인다
export function reportBundleLabel({ others, otherVersionCount }: ReturnType<typeof reportBundle>) {
  const label = `같은 글 대기 신고 ${others.length}건도 같은 결과로 처리`;
  return otherVersionCount > 0 ? `${label} (다른 버전 ${otherVersionCount}건 포함)` : label;
}

export const reportMineNotice = (count: number) => `내가 신고한 ${count}건은 묶지 않아요. 다른 관리자가 처리해야 해요.`;

// 묶어 처리한 뒤의 안내 (#1088-R4). 한 건만 처리했으면 지금처럼 안내하지 않는다
export function reportBundleDoneMessage({ status, alsoDecidedCount }: AdminReportDetailItem) {
  if (!alsoDecidedCount) return null;
  return `신고 ${1 + alsoDecidedCount}건을 ${status === "DISMISSED" ? "기각했어요" : "처리했어요"}.`;
}

// 앞뒤 공백을 지운 메모가 1~500자일 때만 요청을 만든다. 아니면 null이고 화면은 요청하지 않는다 (#746-R1).
// 묶으면 지금 보이는 같은 글 대기 신고 중 내가 신고하지 않은 것 전부의 ID·버전을 담는다 (#1088-R4)
export function reportDecision(
  detail: AdminReportDetailItem, resolution: AdminReportResolution, note: string, bundle = false,
): AdminReportDecision | null {
  const trimmed = note.trim();
  if (!trimmed || trimmed.length > REPORT_NOTE_MAX) return null;
  const decision: AdminReportDecision = { resolution, version: detail.version, targetVersion: detail.targetVersion, note: trimmed };
  const { others } = reportBundle(detail);
  if (bundle && others.length > 0) {
    decision.alsoDecide = others.map(({ reportId, version }) => ({ reportId: Number(reportId), version }));
  }
  return decision;
}

// 공개 글만 숨기고 나머지는 신고만 처리한다 (#92-S3). ‘게시글 숨김’ 옆 안내
export const hidesOnlyReport = (detail: AdminReportDetailItem) => detail.targetState !== "VISIBLE";

// 저장 응답이 처리된 상세일 때만 화면에 쓴다. 아직 대기이거나 처리 정보(처리자·처리 시각·메모)가 없으면 저장 결과를
// 확인하지 못한 것이다. 상세 조회는 처리 API 전의 기존 행 때문에 처리 정보 없는 처리 상태도 받지만, 새 저장 응답은
// 처리 정보를 꼭 가진다 (#746-R2, PR #1012 리뷰). 처리 정보 셋은 toDetail이 모두 있거나 모두 없게 맞춘다
export const isDecided = (detail: AdminReportDetailItem) => detail.status !== "PENDING" && detail.processedAt !== null;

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
