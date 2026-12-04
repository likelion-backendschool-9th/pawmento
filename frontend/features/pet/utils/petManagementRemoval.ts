import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError } from "../../../lib/http/apiClient.ts";

type RemovalError = {
  status: "login-required" | "forbidden" | "missing" | "conflict" | "unconfirmed";
  message: string;
};

export function petRemovalError(cause: unknown): RemovalError {
  const error = cause instanceof ApplicationError && !(cause instanceof ApiError) ? cause : undefined;
  switch (error?.code) {
    case "UNAUTHORIZED":
      return { status: "login-required", message: "프로필을 제거하려면 로그인해 주세요." };
    case "FORBIDDEN":
      return { status: "forbidden", message: "이 반려동물의 프로필을 제거할 권한이 없어요." };
    case "NOT_FOUND":
      return { status: "missing", message: "반려동물을 찾을 수 없어요. 관리 목록을 확인해 주세요." };
    case "CONFLICT":
      return { status: "conflict", message: error.message };
    default:
      return { status: "unconfirmed", message: "제거 결과를 확인하지 못했어요. 최신 프로필을 확인해 주세요." };
  }
}
