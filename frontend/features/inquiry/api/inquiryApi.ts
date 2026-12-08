import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";
import {
  inquiryDraftProblem,
  type InquiryDraft,
  type InquiryStatus,
} from "../utils/inquiryForm.ts";

// 회원이 보는 내 문의 (#956-R2). ID는 화면에서 문자열로 다룬다
export type MyInquiry = {
  inquiryId: string;
  category: string;
  title: string;
  content: string;
  status: InquiryStatus;
  answer: string | null;
  answeredAt: string | null;
  createdAt: string;
};

export type MyInquiryPage = { items: MyInquiry[]; page: number; totalPages: number };

const STATUSES = new Set(["WAITING", "ANSWERED", "CLOSED"]);
const invalid = () => new ApplicationError("INVALID_RESPONSE", "문의 정보를 확인하지 못했어요.");

function record(value: unknown): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw invalid();
  return value as Record<string, unknown>;
}

const text = (value: unknown) => {
  if (typeof value !== "string") throw invalid();
  return value;
};
const optionalText = (value: unknown) => (value === null ? null : text(value));
const time = (value: unknown) => {
  const result = text(value);
  if (Number.isNaN(Date.parse(result))) throw invalid();
  return result;
};
const count = (value: unknown) => {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 0) throw invalid();
  return value;
};

function myInquiry(value: unknown): MyInquiry {
  const dto = record(value);
  const id = dto.inquiryId;
  if (typeof id !== "number" || !Number.isSafeInteger(id) || id < 1) throw invalid();
  if (typeof dto.status !== "string" || !STATUSES.has(dto.status)) throw invalid();
  return {
    inquiryId: String(id),
    category: text(dto.category),
    title: text(dto.title),
    content: text(dto.content),
    status: dto.status as InquiryStatus,
    answer: optionalText(dto.answer),
    answeredAt: dto.answeredAt === null ? null : time(dto.answeredAt),
    createdAt: time(dto.createdAt),
  };
}

export function createInquiryApi(http: ApiClient) {
  return {
    // 서버와 같은 규칙으로 먼저 보고, 앞뒤 공백을 지운 값을 보낸다 (#956-S1)
    async submit(draft: InquiryDraft): Promise<MyInquiry> {
      const problem = inquiryDraftProblem(draft);
      if (problem) throw new ApplicationError("VALIDATION", problem);
      const body = { category: draft.category, title: draft.title.trim(), content: draft.content.trim() };
      return myInquiry(await http.post<unknown>("/inquiries", body));
    },

    // 내 문의 내역. 최신순 20건씩이고 page는 0부터 센다 (#956-R2)
    async listMine(page: number, signal?: AbortSignal): Promise<MyInquiryPage> {
      if (!Number.isSafeInteger(page) || page < 0) throw new ApplicationError("VALIDATION", "page를 확인해 주세요.");
      const dto = record(await http.get<unknown>(`/inquiries/me?page=${page}`, signal));
      if (!Array.isArray(dto.items)) throw invalid();
      return { items: dto.items.map(myInquiry), page: count(dto.page), totalPages: count(dto.totalPages) };
    },
  };
}

export type InquiryApi = ReturnType<typeof createInquiryApi>;
