import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";

export type AdminInquiryStatus = "WAITING" | "ANSWERED" | "CLOSED";

// 보낸 회원. 탈퇴 처리 중이거나 없는 회원은 닉네임·태그가 null이고 withdrawn이 true다 (#956-R3)
export type AdminInquirySender = { memberId: string; nickname: string | null; tag: string | null; withdrawn: boolean };

export type AdminInquiryItem = {
  inquiryId: number;
  category: string;
  title: string;
  member: AdminInquirySender;
  createdAt: string;
  status: AdminInquiryStatus;
  answeredAt: string | null;
};

export type AdminInquiryDetail = AdminInquiryItem & {
  content: string;
  answer: string | null;
  answeredBy: string | null;
  version: number;
};

export type AdminInquiryPage = { items: AdminInquiryItem[]; page: number; totalPages: number };

const STATUSES = new Set<string>(["WAITING", "ANSWERED", "CLOSED"]);
const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "문의 정보를 확인하지 못했어요."); };
const count = (value: unknown): value is number => typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
const id = (value: unknown) => (count(value) && value > 0 ? value : invalid());
const text = (value: unknown) => (typeof value === "string" ? value : invalid());
const optionalText = (value: unknown) => (value === null ? null : text(value));
const time = (value: unknown) => (typeof value === "string" && !Number.isNaN(Date.parse(value)) ? value : invalid());
const record = (value: unknown) =>
  typeof value === "object" && value !== null && !Array.isArray(value) ? value as Record<string, unknown> : invalid();

function toSender(value: unknown): AdminInquirySender {
  const dto = record(value);
  if (typeof dto.withdrawn !== "boolean") return invalid();
  const nickname = optionalText(dto.nickname);
  const tag = optionalText(dto.tag);
  if (!dto.withdrawn && (nickname === null || tag === null)) return invalid();
  return { memberId: String(id(dto.memberId)), nickname, tag, withdrawn: dto.withdrawn };
}

function toItem(value: unknown): AdminInquiryItem {
  const dto = record(value);
  if (!STATUSES.has(dto.status as string)) return invalid();
  return {
    inquiryId: id(dto.inquiryId),
    category: text(dto.category),
    title: text(dto.title),
    member: toSender(dto.member),
    createdAt: time(dto.createdAt),
    status: dto.status as AdminInquiryStatus,
    answeredAt: dto.answeredAt === null ? null : time(dto.answeredAt),
  };
}

function toDetail(value: unknown): AdminInquiryDetail {
  const dto = record(value);
  if (!count(dto.version)) return invalid();
  return {
    ...toItem(dto),
    content: text(dto.content),
    answer: optionalText(dto.answer),
    answeredBy: dto.answeredBy === null ? null : String(id(dto.answeredBy)),
    version: dto.version,
  };
}

function toPage(value: unknown): AdminInquiryPage {
  const dto = record(value);
  if (!Array.isArray(dto.items) || !count(dto.page) || !count(dto.totalPages)) return invalid();
  return { items: dto.items.map(toItem), page: dto.page, totalPages: dto.totalPages };
}

const codes: Record<number, string> = { 400: "VALIDATION", 401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "NOT_FOUND", 409: "CONFLICT" };

// 화면이 HTTP 상태를 몰라도 되도록 애플리케이션 오류 코드로 바꾼다. 질문 관리와 같다 (#956-R4·R5)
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

export function createAdminInquiryApi(http: ApiClient) {
  return {
    // status가 없으면 전체다. page는 0부터 센다 (#956-R3)
    list({ status, page }: { status?: AdminInquiryStatus; page: number }, signal?: AbortSignal) {
      const query = new URLSearchParams();
      if (status) query.set("status", status);
      query.set("page", String(page));
      return call(() => http.get(`/admin/inquiries?${query}`, signal), toPage);
    },
    get(inquiryId: number, signal?: AbortSignal) {
      return call(() => http.get(`/admin/inquiries/${inquiryId}`, signal), toDetail);
    },
    // 상세에서 읽은 version과 함께 보낸다. 다르면 CONFLICT다 (#956-R4)
    answer(inquiryId: number, version: number, answer: string) {
      return call(() => http.put(`/admin/inquiries/${inquiryId}/answer`, { answer, version }), toDetail);
    },
  };
}

export type AdminInquiryApi = ReturnType<typeof createAdminInquiryApi>;
