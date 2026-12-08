import { inquiryStatusFilters, type InquiryStatusFilter } from "../types/adminInquiry.ts";

const ANSWER_MAX = 2000;
// API의 page는 0부터 세고 107374182까지 받는다(오프셋 page × 20이 int에 들어가는 범위, PR #976 리뷰). 화면 쪽은 1부터 센다
const MAX_PAGE = 107_374_183;

// 주소의 조건을 읽는다. status가 없으면 답변 대기, 모르는 값은 전체, 잘못된 page는 1쪽이다 (#956-R3)
export function readInquirySearch(search: URLSearchParams): { status: InquiryStatusFilter; page: number } {
  const raw = search.get("status");
  const status = raw === null ? "WAITING" : inquiryStatusFilters.find(({ value }) => value === raw)?.value ?? "ALL";
  return { status, page: parseInquiryPage(search.get("page")) };
}

export function parseInquiryPage(value: string | null) {
  if (!value || !/^\d{1,9}$/.test(value)) return 1;
  const page = Number(value);
  return page >= 1 && page <= MAX_PAGE ? page : 1;
}

export function parseInquiryId(value: string | null) {
  if (!value || !/^[1-9]\d{0,15}$/.test(value)) return null;
  const id = Number(value);
  return Number.isSafeInteger(id) ? id : null;
}

// 데모(`/admin-preview?view=inquiries&…`)와 실제(`/admin/inquiries?…`)가 같은 주소 형식을 쓴다. 기본값(답변 대기·1쪽)은 뺀다
export function inquirySearch({ status = "WAITING", page = 1, inquiryId }: {
  status?: InquiryStatusFilter;
  page?: number;
  inquiryId?: number;
} = {}) {
  const query = new URLSearchParams();
  if (status !== "WAITING") query.set("status", status);
  if (page > 1) query.set("page", String(page));
  if (inquiryId) query.set("inquiry", String(inquiryId));
  return query;
}

// 서버와 같은 기준이다. 앞뒤 공백을 지우고 코드 포인트로 1~2,000자, 저장할 수 없는 NUL은 거절한다 (#956-R4)
export function normalizeAnswerInput(input: string) {
  const text = input.trim();
  const length = [...text].length;
  return length >= 1 && length <= ANSWER_MAX && !text.includes("\u0000") ? text : null;
}

export function answerLength(input: string) {
  return [...input.trim()].length;
}
