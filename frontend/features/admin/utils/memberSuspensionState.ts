import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminMemberSuspension, AdminMemberSuspensionHistory } from "../types/adminMember.ts";

export const SUSPENSION_REASON_MAX = 500;
export const SUSPEND_REASON_ERROR = "정지 사유는 1~500자로 입력해 주세요.";
export const LIFT_REASON_ERROR = "해제 사유는 1~500자로 입력해 주세요.";
export const SUSPENSION_SAVE_ERROR = "일시적으로 저장하지 못했어요. 다시 시도해 주세요.";
export const SUSPENSION_MAIL_NOT_SENT = "안내 메일을 보내지 못했어요. 메일 다시 보내기를 눌러 주세요.";

// 사유는 앞뒤 공백을 지워 1~500자일 때만 요청한다. 보낼 때는 입력한 그대로 보낸다 (#1017-R5, #1017-S1)
export function isSuspensionReason(text: string): boolean {
  const length = text.trim().length;
  return length >= 1 && length <= SUSPENSION_REASON_MAX;
}

export type SuspensionMailState = "sent" | "failed" | "pending";

// 정지 안내 메일 상태 (#1017-R5). 보냈으면 sent, 마지막 시도가 실패했으면 failed,
// 시도 뒤 결과가 없거나 아직 시도 전이면 pending(보내는 중이거나 결과를 확인하지 못함)이다
export function suspensionMailState(suspension: Pick<AdminMemberSuspension, "noticeAttemptedAt" | "noticeSentAt" | "noticeFailedAt">):
  SuspensionMailState {
  const { noticeAttemptedAt, noticeSentAt, noticeFailedAt } = suspension;
  if (noticeSentAt !== null) return "sent";
  // 실패 뒤에 새로 시도했으면 그 시도의 결과를 아직 모른다
  if (noticeFailedAt !== null && (noticeAttemptedAt === null || Date.parse(noticeFailedAt) >= Date.parse(noticeAttemptedAt))) return "failed";
  return "pending";
}

export type SuspensionFailure =
  | { kind: "message"; message: string }
  | { kind: "conflict"; message: string }
  | { kind: "inDoubt"; message: string }
  | { kind: "unauthorized" | "forbidden" | "missing" }
  | { kind: "error" };

// 정지·해제·메일 다시 보내기의 실패 (#1017-R5). 400은 서버 문구를 보이고 입력을 남기고, 409는 서버 문구를 보이고 이력을 다시 읽는다.
// 결과를 모르는 메일(409 SUSPENSION_NOTICE_IN_DOUBT)은 확인을 받는다. 401·403은 회원 결과를 비우고, 그 밖은 일시 오류다
export function suspensionFailure(cause: unknown): SuspensionFailure {
  if (!(cause instanceof ApplicationError)) return { kind: "error" };
  switch (cause.code) {
    case "VALIDATION": return { kind: "message", message: cause.message || SUSPENSION_SAVE_ERROR };
    case "CONFLICT": return { kind: "conflict", message: cause.message || "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요." };
    case "SUSPENSION_NOTICE_IN_DOUBT": return { kind: "inDoubt", message: cause.message };
    case "UNAUTHORIZED": return { kind: "unauthorized" };
    case "FORBIDDEN": return { kind: "forbidden" };
    case "NOT_FOUND": return { kind: "missing" };
    default: return { kind: "error" };
  }
}

export type SuspensionLoadFailure = "error" | "missing" | "unauthorized" | "forbidden";

export function suspensionLoadFailure(cause: unknown): SuspensionLoadFailure {
  const kind = suspensionFailure(cause).kind;
  return kind === "missing" || kind === "unauthorized" || kind === "forbidden" ? kind : "error";
}

// 한 회원의 정지 상태 (#1017-R4·R5). 다시 읽을 때마다 번호를 새로 붙이고, 이전 번호의 늦은 응답은 버린다.
// 다시 읽는 동안에도 앞서 읽은 이력은 남겨 화면이 깜박이지 않게 한다. 다른 회원을 찾으면 화면이 이 상태를 새로 만든다
export type SuspensionLoad = {
  request: number;
  loading: boolean;
  result?: { state: "ready"; history: AdminMemberSuspensionHistory } | { state: SuspensionLoadFailure };
};
export type SuspensionLoadAction =
  | { type: "reload" }
  | { type: "settle"; request: number; result: NonNullable<SuspensionLoad["result"]> };

export const initialSuspensionLoad: SuspensionLoad = { request: 0, loading: true };

export function suspensionLoad(state: SuspensionLoad, action: SuspensionLoadAction): SuspensionLoad {
  if (action.type === "reload") return { request: state.request + 1, loading: true, result: state.result };
  return action.request === state.request ? { request: state.request, loading: false, result: action.result } : state;
}

// 기본 정보의 ‘정지 중’ 표시 (#1017-R5). 이력을 읽는 동안이나 읽지 못했으면 표시하지 않는다
export function isSuspendedNow(load: SuspensionLoad): boolean {
  return !load.loading && load.result?.state === "ready" && load.result.history.active !== null;
}
