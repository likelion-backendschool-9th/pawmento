import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { isCalendarDate } from "../../../lib/calendar.ts";
import type { CurrentPrompt, PromptSummary, ServerAnswer, QuestionFile, QuestionMode, QuestionPage } from "../types/QuestionRead.ts";

type Json = Record<string, unknown>;
function invalid(): never { throw new ApplicationError("INVALID_RESPONSE", "질문 응답을 확인하지 못했어요. 다시 불러와 주세요."); }
function object(value: unknown): Json { if (!value || typeof value !== "object" || Array.isArray(value)) return invalid(); return value as Json; }
function id(value: unknown): string {
  if ((typeof value !== "string" && typeof value !== "number") || (typeof value === "number" && !Number.isSafeInteger(value)) || !/^[1-9]\d*$/.test(String(value))) return invalid();
  return String(value);
}
function text(value: unknown): string { return typeof value === "string" ? value : invalid(); }
function integer(value: unknown, min = 0): number { return Number.isSafeInteger(value) && Number(value) >= min ? Number(value) : invalid(); }
function timestamp(value: unknown): string { const s = text(value); return Number.isFinite(Date.parse(s)) ? s : invalid(); }
function mode(value: unknown): QuestionMode { return value === "ACTIVE" || value === "GARDEN" ? value : invalid(); }
function prompt(value: unknown) {
  const p = object(value);
  return { promptId: id(p.promptId), questionId: id(p.questionId), question: text(p.question), sequence: integer(p.sequence, 1), assignedAt: timestamp(p.assignedAt) };
}
function summary(value: unknown, petId: string, expectedMode?: QuestionMode): PromptSummary {
  const p = object(value), result = { ...prompt(p), petId: id(p.petId), mode: mode(p.mode),
    completedAt: p.completedAt === null ? null : timestamp(p.completedAt), answerCount: integer(p.answerCount),
    myAnswerId: p.myAnswerId === null ? null : id(p.myAnswerId), canAnswer: p.canAnswer };
  if (result.petId !== petId || (expectedMode && result.mode !== expectedMode) || typeof result.canAnswer !== "boolean") return invalid();
  return { ...result, canAnswer: result.canAnswer };
}
export function mapQuestionAnswer(value: unknown, petId: string, answerId?: string): ServerAnswer {
  const a = object(value), author = object(a.author);
  const result = { answerId: id(a.answerId), petId: id(a.petId), promptId: id(a.promptId), mode: mode(a.mode), questionId: id(a.questionId),
    question: text(a.question), content: text(a.content), author: { memberId: id(author.memberId), displayName: text(author.displayName) },
    answeredAt: timestamp(a.answeredAt), answeredDate: text(a.answeredDate), updatedAt: timestamp(a.updatedAt), version: integer(a.version) };
  if (result.petId !== petId || (answerId && result.answerId !== answerId) || !isCalendarDate(result.answeredDate) || !Array.isArray(a.attachments)) return invalid();
  const attachments = a.attachments.map((value): QuestionFile => {
    const f = object(value), assetId = id(f.assetId);
    if (!["IMAGE", "AUDIO"].includes(String(f.type)) || typeof f.available !== "boolean") return invalid();
    const base = `/api/v1/questions/answers/${result.answerId}/attachments/${assetId}`;
    if (f.available && (f.contentUrl !== `${base}/content?petId=${petId}` || (f.thumbnailUrl !== null && (f.type !== "IMAGE" || f.thumbnailUrl !== `${base}/thumbnail?petId=${petId}`)))) return invalid();
    return { assetId, type: f.type as QuestionFile["type"], available: f.available,
      contentUrl: f.available ? f.contentUrl as string : null, thumbnailUrl: f.available ? f.thumbnailUrl as string | null : null };
  });
  return { ...result, attachments };
}
function page<T>(value: unknown, requested: number, map: (item: unknown) => T): QuestionPage<T> {
  const p = object(value);
  if (!Array.isArray(p.items) || p.page !== requested || p.size !== 10) return invalid();
  return { items: p.items.map(map), page: integer(p.page), size: integer(p.size, 1), totalElements: integer(p.totalElements), totalPages: integer(p.totalPages) };
}
function pageQuery(pet: string, index: number) { if (!Number.isSafeInteger(index) || index < 0) return invalid(); return `petId=${id(pet)}&page=${index}&size=10`; }
export function questionReadRoute(path: string, petId: string) {
  const base = `/pets/${petId}/questions`;
  if (path === `${base}/history`) return { kind: "history" as const };
  const rest = path.startsWith(`${base}/`) ? path.slice(base.length + 1) : "";
  const match = /^(prompts|answers)\/([1-9]\d*)$/.exec(rest);
  return match ? { kind: match[1] === "prompts" ? "prompt" as const : "answer" as const, id: match[2] } : null;
}
// 현재 질문 응답 검사. 홈의 GET 전용 조회와 질문 화면의 배정(POST)이 같은 규칙을 쓴다
function currentPrompt(value: unknown, petId: string, expectedMode: QuestionMode): CurrentPrompt {
  const r = object(value);
  if (id(r.petId) !== petId || mode(r.mode) !== expectedMode) return invalid();
  return { petId, mode: expectedMode, prompt: r.prompt === null ? null : prompt(r.prompt) };
}
export function createQuestionReadApi(http: ApiClient) {
  /** 일상 홈의 질문 카드용. 배정 전이면 prompt가 null이고, 배정(POST)은 하지 않는다(#692-R2) */
  async function currentOnly(pet: string, expectedMode: QuestionMode, signal?: AbortSignal): Promise<CurrentPrompt> {
    const petId = id(pet);
    return currentPrompt(await http.get(`/questions/prompts/current?petId=${petId}`, signal), petId, expectedMode);
  }
  return {
    // 질문 화면용. 배정 전이면 배정(POST)한다
    async current(pet: string, expectedMode: QuestionMode, signal?: AbortSignal): Promise<CurrentPrompt> {
      const result = await currentOnly(pet, expectedMode, signal);
      if (result.prompt) return result;
      signal?.throwIfAborted();
      return currentPrompt(await http.post(`/questions/prompts/current?petId=${result.petId}`, undefined, signal), result.petId, expectedMode);
    },
    currentOnly,
    /** 그 질문에 요청한 회원이 남긴 답변 하나. 가족의 답변은 홈에 넣지 않는다(#692-R2) */
    async myAnswer(pet: string, promptId: string, memberId: string, signal?: AbortSignal): Promise<ServerAnswer | null> {
      const petId = id(pet), pid = id(promptId), author = id(memberId);
      const p = object(await http.get(`/questions/answers?petId=${petId}&promptId=${pid}&authorMemberId=${author}&page=0&size=1`, signal));
      if (!Array.isArray(p.items) || p.items.length > 1 || p.page !== 0 || p.size !== 1) return invalid();
      const answer = p.items.length ? mapQuestionAnswer(p.items[0], petId) : null;
      if (answer && (answer.promptId !== pid || answer.author.memberId !== author)) return invalid();
      return answer;
    },
    async prompts(pet: string, expectedMode: QuestionMode, index = 0, signal?: AbortSignal) {
      const petId = id(pet);
      return page(await http.get(`/questions/prompts?${pageQuery(petId, index)}&mode=${expectedMode}`, signal), index, v => summary(v, petId, expectedMode));
    },
    async prompt(pet: string, promptId: string, index = 0, signal?: AbortSignal) {
      const petId = id(pet), pid = id(promptId), dto = object(await http.get(`/questions/prompts/${pid}?${pageQuery(petId, index)}`, signal));
      const p = summary(dto.prompt, petId);
      if (p.promptId !== pid) return invalid();
      const answers = page(dto.answers, index, v => mapQuestionAnswer(v, petId));
      if (answers.items.some(a => a.promptId !== pid || a.mode !== p.mode || a.questionId !== p.questionId)) return invalid();
      return { prompt: p, answers };
    },
    async answer(pet: string, answerId: string, signal?: AbortSignal) {
      const petId = id(pet), aid = id(answerId);
      return mapQuestionAnswer(await http.get(`/questions/answers/${aid}?petId=${petId}`, signal), petId, aid);
    },
    async preview(pet: string, p: PromptSummary, memberId: string, signal?: AbortSignal) {
      if (!p.myAnswerId) return null;
      const a = await this.answer(pet, p.myAnswerId, signal);
      if (a.author.memberId !== memberId || a.promptId !== p.promptId || a.mode !== p.mode || a.questionId !== p.questionId) return invalid();
      return a;
    },
  };
}

/** 화면은 HTTP 구현 대신 분류된 조회 실패만 소비한다. */
export function questionReadFailure(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "SESSION_LOST";
    if (cause.status === 403) return "FORBIDDEN";
    if (cause.status === 404) return "NOT_FOUND";
  }
  return "RETRY";
}
