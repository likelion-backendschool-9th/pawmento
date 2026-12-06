import type { AdminQuestionApi } from "../../question/api/adminQuestionApi.ts";
import type { AdminQuestion, AdminQuestionMode } from "../../question/types/AdminQuestion.ts";
import type { AdminQuestionRow, AdminQuestionSource, QuestionMode } from "../types/adminQuestion.ts";
import { formatReportTime } from "../utils/reportListState.ts";

const toApiMode: Record<QuestionMode, AdminQuestionMode> = { "일상": "ACTIVE", "정원": "GARDEN" };
const toScreenMode: Record<AdminQuestionMode, QuestionMode> = { ACTIVE: "일상", GARDEN: "정원" };

function toRow(question: AdminQuestion): AdminQuestionRow {
  return {
    id: question.questionId,
    text: question.content,
    mode: toScreenMode[question.mode],
    enabled: question.enabled,
    createdAt: formatReportTime(question.createdAt),
    updatedAt: formatReportTime(question.updatedAt),
    version: question.version,
  };
}

// 실제 질문 API를 화면 출처로 바꾼다. 화면의 쪽은 1부터, API는 0부터 센다 (#750-R1·R2)
export function createHttpQuestionSource(api: AdminQuestionApi): AdminQuestionSource {
  return {
    async list(filter, page) {
      const query = {
        ...(filter.mode !== "전체" && { mode: toApiMode[filter.mode] }),
        ...(filter.status !== "전체" && { enabled: filter.status === "활성" }),
        ...(filter.q && { q: filter.q }),
      };
      let result = await api.list({ ...query, page: page - 1 });
      // 요청한 쪽이 범위를 넘어 빈 목록이 오면 마지막 쪽을 다시 읽는다 (#750-R1)
      if (!result.items.length && result.totalPages >= 1 && page > result.totalPages) {
        result = await api.list({ ...query, page: result.totalPages - 1 });
      }
      return { page: result.page + 1, pageCount: Math.max(1, result.totalPages), items: result.items.map(toRow) };
    },
    get: async (id) => toRow(await api.get(id)),
    create: async (mode, text) => toRow(await api.create(toApiMode[mode], text)),
    update: async (id, version, change) =>
      toRow(await api.update(id, version, "text" in change ? { content: change.text } : { enabled: change.enabled })),
  };
}
