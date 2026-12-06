import { questionModeFilters, questionStatusFilters, type QuestionListFilter } from "../types/adminQuestion.ts";

const questionTextLimit = 300;

// 실제 질문 API의 strip 후 1~300자 기준을 따르고, 저장할 수 없는 널 문자는 거절한다.
export function normalizeQuestionInput(input: string) {
  const text = input.trim();
  return text.length <= questionTextLimit && !text.includes("\u0000") ? text : null;
}

export function parseQuestionSearch(input: string) {
  const q = normalizeQuestionInput(input);
  return q === null ? { status: "invalid" } as const : { status: "valid", q } as const;
}

// API의 page는 0부터 세는 int라 화면 쪽 번호는 2,147,483,648까지 받는다 (#750-R1)
const maxPage = 2_147_483_648;

// 주소의 쪽 번호를 요청 전에 정리한다. 숫자가 아니거나 범위를 벗어나면 1쪽이다 (#750-R1)
export function parseQuestionPage(value: string | null) {
  if (!value || !/^\d{1,10}$/.test(value)) return 1;
  const page = Number(value);
  return page >= 1 && page <= maxPage ? page : 1;
}

// 주소의 검색 조건을 읽는다. 모르는 모드·상태는 ‘전체’, 301자 이상 검색어는 검색 없이 읽고 searchInvalid로 알린다 (#750-R1)
export function readQuestionSearch(search: URLSearchParams): { filter: QuestionListFilter; page: number; searchInvalid: boolean } {
  const q = parseQuestionSearch(search.get("q") ?? "");
  return {
    filter: {
      q: q.status === "valid" ? q.q : "",
      mode: questionModeFilters.find((option) => option === search.get("mode")) ?? "전체",
      status: questionStatusFilters.find((option) => option === search.get("status")) ?? "전체",
    },
    page: parseQuestionPage(search.get("page")),
    searchInvalid: q.status === "invalid",
  };
}

// 데모(`/admin-preview?view=questions&…`)와 실제(`/admin/questions?…`)가 같은 주소 형식을 쓴다
export function questionSearch({ filter, page, questionId }: {
  filter?: QuestionListFilter;
  page?: number;
  questionId?: number | "new";
} = {}) {
  const query = new URLSearchParams();
  if (filter?.q) query.set("q", filter.q);
  if (filter && filter.mode !== "전체") query.set("mode", filter.mode);
  if (filter && filter.status !== "전체") query.set("status", filter.status);
  if (page && page > 1) query.set("page", String(page));
  if (questionId) query.set("question", String(questionId));
  return query;
}

export function parseQuestionId(value: string | null) {
  if (value === "new") return "new" as const;
  if (!value || !/^[1-9]\d{0,15}$/.test(value)) return null;
  const id = Number(value);
  return Number.isSafeInteger(id) ? id : null;
}

// 문구 저장이 성공하면 입력칸을 저장된 문구로 맞춘다. 응답을 기다리는 동안 더 고쳤으면 고친 문구를 남긴다 (#750-R2, #830 리뷰)
export function draftAfterSave(current: string, submitted: string, saved: string) {
  return current === submitted ? saved : current;
}
