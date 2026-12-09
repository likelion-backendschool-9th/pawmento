import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";

// 관리자가 보는 공지 (#1065-R3). 회원 응답과 달리 작성·수정한 관리자 ID와 version이 있다
export type AdminNotice = {
  noticeId: number;
  title: string;
  body: string;
  createdAt: string;
  createdBy: string;
  updatedAt: string | null;
  updatedBy: string | null;
  version: number;
};

/** page는 0부터 센다 */
export type AdminNoticePage = { items: AdminNotice[]; page: number; totalPages: number };

export type AdminNoticeDraft = { title: string; body: string };

const invalid = (): never => {
  throw new ApplicationError("INVALID_RESPONSE", "공지 정보를 확인하지 못했어요.");
};

function record(value: unknown): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return invalid();
  return value as Record<string, unknown>;
}

const text = (value: unknown) => (typeof value === "string" ? value : invalid());
const time = (value: unknown) => {
  const result = text(value);
  return Number.isNaN(Date.parse(result)) ? invalid() : result;
};
const count = (value: unknown) =>
  typeof value === "number" && Number.isSafeInteger(value) && value >= 0 ? value : invalid();
const id = (value: unknown) => (count(value) >= 1 ? (value as number) : invalid());
const adminId = (value: unknown) => String(id(value));

function toNotice(value: unknown): AdminNotice {
  const dto = record(value);
  return {
    noticeId: id(dto.noticeId),
    title: text(dto.title),
    body: text(dto.body),
    createdAt: time(dto.createdAt),
    createdBy: adminId(dto.createdBy),
    updatedAt: dto.updatedAt === null ? null : time(dto.updatedAt),
    updatedBy: dto.updatedBy === null ? null : adminId(dto.updatedBy),
    version: count(dto.version),
  };
}

function toPage(value: unknown): AdminNoticePage {
  const dto = record(value);
  if (!Array.isArray(dto.items)) return invalid();
  return { items: dto.items.map(toNotice), page: count(dto.page), totalPages: count(dto.totalPages) };
}

const codes: Record<number, string> = { 400: "VALIDATION", 401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "NOT_FOUND", 409: "CONFLICT" };

// 화면이 HTTP 상태를 몰라도 되도록 애플리케이션 오류 코드로 바꾼다. 서버 문구는 그대로 둔다(문의 관리와 같음)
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

export function createAdminNoticeApi(http: ApiClient) {
  return {
    // 최신 작성순 20건씩. page는 0부터 센다 (#1065-R3)
    list(page: number, signal?: AbortSignal) {
      return call(() => http.get(`/admin/notices?page=${page}`, signal), toPage);
    },
    // 409 뒤 최신 불러오기에서 ID로 지금 상태를 읽는다 (#1065-R3·R6)
    get(noticeId: number, signal?: AbortSignal) {
      return call(() => http.get(`/admin/notices/${noticeId}`, signal), toNotice);
    },
    write({ title, body }: AdminNoticeDraft) {
      return call(() => http.post("/admin/notices", { title, body }), toNotice);
    },
    // 목록이나 한 건 조회에서 읽은 version과 함께 보낸다. 다르면 CONFLICT다 (#1065-R2)
    edit(noticeId: number, version: number, { title, body }: AdminNoticeDraft) {
      return call(() => http.put(`/admin/notices/${noticeId}`, { title, body, version }), toNotice);
    },
    remove(noticeId: number, version: number) {
      return call(() => http.delete(`/admin/notices/${noticeId}?version=${version}`), () => undefined);
    },
  };
}

export type AdminNoticeApi = ReturnType<typeof createAdminNoticeApi>;
