import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { mapQuestionAnswer } from "./questionReadApi.ts";

function id(value: string) { if (!/^[1-9]\d*$/.test(value)) throw new ApplicationError("VALIDATION", "질문 정보를 확인해 주세요."); return value; }
function version(value: number) { if (!Number.isSafeInteger(value) || value < 0) throw new ApplicationError("VALIDATION", "답변 버전을 확인해 주세요."); return value; }
function content(value: string) { if (typeof value !== "string" || !value.trim() || value.length > 3000) throw new ApplicationError("VALIDATION", "답변을 1~3,000자로 작성해 주세요."); return value; }
export function createQuestionWriteApi(http: ApiClient) {
  return {
    async create(pet: string, prompt: string, body: string) {
      const petId = id(pet), promptId = id(prompt);
      const dto = await http.post<{ answer: unknown; completedNow: boolean; nextAssignmentRequired: boolean }>(`/questions/prompts/${promptId}/answers?petId=${petId}`, { content: content(body) });
      if (!dto || typeof dto.completedNow !== "boolean" || typeof dto.nextAssignmentRequired !== "boolean") throw new ApplicationError("INVALID_RESPONSE", "저장 결과를 확인하지 못했어요.");
      const answer = mapQuestionAnswer(dto.answer, petId);
      if (answer.promptId !== promptId) throw new ApplicationError("INVALID_RESPONSE", "저장된 질문이 일치하지 않아요.");
      return { ...dto, answer };
    },
    async edit(pet: string, answer: string, originalVersion: number, body: string) {
      const petId = id(pet), answerId = id(answer);
      // 첨부는 이 단계에서 편집하지 않는다. unavailable 첨부까지 모두 생략 보존한다.
      const dto = await http.patch(`/questions/answers/${answerId}?petId=${petId}`, { content: content(body), version: version(originalVersion) });
      const result = mapQuestionAnswer(dto, petId, answerId);
      if (result.version <= originalVersion) throw new ApplicationError("INVALID_RESPONSE", "수정 결과를 확인하지 못했어요.");
      return result;
    },
    delete(pet: string, answer: string, originalVersion: number) {
      return http.delete(`/questions/answers/${id(answer)}?petId=${id(pet)}&version=${version(originalVersion)}`);
    },
  };
}
export type QuestionWriteFailure = "unauthorized" | "forbidden" | "missing" | "conflict" | "invalid" | "unknown";
export function questionWriteFailure(cause: unknown): QuestionWriteFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "unauthorized";
    if (cause.status === 403) return "forbidden";
    if (cause.status === 404) return "missing";
    if (cause.status === 409) return "conflict";
    if (cause.status >= 400 && cause.status < 500) return "invalid";
  }
  return cause instanceof ApplicationError && cause.code === "VALIDATION" ? "invalid" : "unknown";
}
