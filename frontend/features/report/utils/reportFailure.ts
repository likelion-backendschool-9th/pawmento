import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

type ReportFailure = { kind: "login-required" } | { kind: "message"; message: string };

export function reportFailure(cause: unknown): ReportFailure {
  if (cause instanceof ApplicationError) {
    const status = "status" in cause ? cause.status : undefined;
    if (status === 404) return { kind: "message", message: "신고할 글을 찾을 수 없어요." };
    // 글 상세의 isLoginRequired와 같은 오류 코드로 로그인 필요 여부를 판단한다.
    if (cause.code === "UNAUTHORIZED") return { kind: "login-required" };
    if (status === 409 || status === 403 || status === 400) {
      return { kind: "message", message: cause.message };
    }
  }
  return { kind: "message", message: "신고를 접수하지 못했어요. 잠시 뒤 다시 시도해 주세요." };
}
