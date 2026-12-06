import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import {
  adminQuestionModes, type AdminQuestion, type AdminQuestionChange, type AdminQuestionListQuery, type AdminQuestionMode,
  type AdminQuestionPage,
} from "../types/AdminQuestion.ts";

const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "질문 정보를 확인하지 못했어요."); };
const count = (value: unknown) => typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
const time = (value: unknown) => typeof value === "string" && !Number.isNaN(Date.parse(value));

// 응답 모양을 확인한다. 모르는 모드나 숫자가 아닌 version은 기본값으로 바꾸지 않고 오류로 처리한다 (#750 화면과 데이터 흐름)
function toQuestion(dto: unknown): AdminQuestion {
  const value = dto as Partial<Record<keyof AdminQuestion, unknown>> | null;
  if (!value || !count(value.questionId) || value.questionId === 0
    || !adminQuestionModes.includes(value.mode as AdminQuestionMode) || typeof value.content !== "string"
    || typeof value.enabled !== "boolean" || !time(value.createdAt) || !time(value.updatedAt) || !count(value.version)) return invalid();
  return {
    questionId: value.questionId as number,
    mode: value.mode as AdminQuestionMode,
    content: value.content,
    enabled: value.enabled,
    createdAt: value.createdAt as string,
    updatedAt: value.updatedAt as string,
    version: value.version as number,
  };
}

function toPage(dto: unknown): AdminQuestionPage {
  const value = dto as Partial<Record<keyof AdminQuestionPage, unknown>> | null;
  if (!value || !Array.isArray(value.items) || !count(value.page) || !count(value.size)
    || !count(value.totalElements) || !count(value.totalPages)) return invalid();
  return {
    items: value.items.map(toQuestion),
    page: value.page as number,
    size: value.size as number,
    totalElements: value.totalElements as number,
    totalPages: value.totalPages as number,
  };
}

const codes: Record<number, string> = { 400: "VALIDATION", 401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "NOT_FOUND", 409: "CONFLICT" };

// 화면이 HTTP 상태를 몰라도 되도록 상태를 애플리케이션 오류 코드로 바꾼다 (#750-R3)
async function call<T>(request: () => Promise<unknown>, convert: (dto: unknown) => T): Promise<T> {
  let dto: unknown;
  try {
    dto = await request();
  } catch (cause) {
    if (cause instanceof ApiError) throw new ApplicationError(codes[cause.status] ?? "REQUEST_FAILED", cause.message);
    throw cause;
  }
  return convert(dto);
}

export function createAdminQuestionApi(http: ApiClient) {
  return {
    list({ mode, enabled, q, page }: AdminQuestionListQuery, signal?: AbortSignal) {
      const query = new URLSearchParams();
      if (mode) query.set("mode", mode);
      if (enabled !== undefined) query.set("enabled", String(enabled));
      if (q) query.set("q", q);
      query.set("page", String(page));
      return call(() => http.get(`/admin/questions?${query}`, signal), toPage);
    },
    get(questionId: number, signal?: AbortSignal) {
      return call(() => http.get(`/admin/questions/${questionId}`, signal), toQuestion);
    },
    create(mode: AdminQuestionMode, content: string) {
      return call(() => http.post("/admin/questions", { mode, content }), toQuestion);
    },
    // 문구 저장은 content만, 활성 전환은 enabled만 상세가 읽은 version과 함께 보낸다 (#750-R2)
    update(questionId: number, version: number, change: AdminQuestionChange) {
      return call(() => http.patch(`/admin/questions/${questionId}`, { ...change, version }), toQuestion);
    },
  };
}

export type AdminQuestionApi = ReturnType<typeof createAdminQuestionApi>;
