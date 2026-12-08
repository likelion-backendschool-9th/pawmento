import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";

// 관리자 조회 API의 HTTP 상태를 화면이 구분하는 코드로 바꾼다. 401은 로그인, 403은 권한, 그 밖은 일시 오류다 (#645-R5).
// 한 건을 읽는 API만 notFound를 켜서 404를 NOT_FOUND로 구분한다 (#745-R3)
export async function adminGet<T>(http: ApiClient, path: string, signal?: AbortSignal, { notFound = false } = {}): Promise<T> {
  try {
    return await http.get<T>(path, signal);
  } catch (cause) {
    if (cause instanceof ApiError) {
      const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN"
        : notFound && cause.status === 404 ? "NOT_FOUND" : "REQUEST_FAILED";
      throw new ApplicationError(code, cause.message);
    }
    throw cause;
  }
}
