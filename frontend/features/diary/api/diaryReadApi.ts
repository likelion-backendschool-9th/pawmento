import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { isCalendarDate, isCalendarMonth } from "../../../lib/calendar.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { DiaryReadCalendar, DiaryReadEntry, DiaryReadFailure, DiaryReadPage } from "../types/DiaryRead.ts";
import type { DiarySummary } from "../types/DiarySummary.ts";

import { inputId } from "./diaryRequestValues.ts";
export { inputId } from "./diaryRequestValues.ts";
import { mapDiaryLocation } from "./diaryLocationValues.ts";

type Id = number | string;
export type EntryDto = Omit<DiaryReadEntry, "diaryId" | "petId" | "createdBy" | "author" | "attachments" | "location"> & {
  diaryId: Id;
  petId: Id;
  createdBy: Id;
  author: { memberId: Id; displayName: string };
  attachments: (Omit<DiaryReadEntry["attachments"][number], "assetId"> & { assetId: Id })[];
  location: null | (Omit<NonNullable<DiaryReadEntry["location"]>, "sourceAssetId"> & { sourceAssetId: Id | null });
};

function invalidResponse(): never {
  throw new ApplicationError("INVALID_RESPONSE", "일기 응답을 확인하지 못했어요. 다시 불러와 주세요.");
}
function responseId(value: Id): string {
  try { return inputId(value); } catch { return invalidResponse(); }
}
export function mapEntry(dto: EntryDto, petId: string, diaryId?: string): DiaryReadEntry {
  if (!dto || !dto.author || !Array.isArray(dto.attachments)) return invalidResponse();
  const result: DiaryReadEntry = {
    ...dto,
    diaryId: responseId(dto.diaryId),
    petId: responseId(dto.petId),
    createdBy: responseId(dto.createdBy),
    author: { memberId: responseId(dto.author.memberId), displayName: dto.author.displayName },
    attachments: dto.attachments.map((file) => {
      if (!file || !["IMAGE", "AUDIO"].includes(file.type) || typeof file.available !== "boolean") return invalidResponse();
      return { ...file, assetId: responseId(file.assetId), contentUrl: file.available ? file.contentUrl : null, thumbnailUrl: file.available ? file.thumbnailUrl : null };
    }),
    location: mapDiaryLocation(dto.location),
  };
  if (result.petId !== petId || (diaryId !== undefined && result.diaryId !== diaryId)) return invalidResponse();
  if (typeof result.content !== "string" || (result.title !== null && typeof result.title !== "string") || typeof result.author.displayName !== "string" || !isCalendarDate(result.recordedDate) || !Number.isSafeInteger(result.version) || result.version < 0) return invalidResponse();
  return result;
}

type SummaryDto = { petId: Id; today: unknown; count: unknown; photos: unknown; onThisDay: unknown };
type SummaryItemDto = { diaryId: Id; title: unknown; recordedDate: unknown; yearsAgo?: unknown; thumbnailUrl: unknown };

// 썸네일은 다이어리 상세의 첨부와 같은 인증 경로만 받는다
function summaryThumbnail(value: unknown, petId: string, diaryId: string, required: boolean): string | null {
  if (value === null && !required) return null;
  if (typeof value !== "string" || !new RegExp(`^/api/v1/diaries/${diaryId}/attachments/[1-9]\\d*/thumbnail\\?petId=${petId}$`).test(value)) return invalidResponse();
  return value;
}
function summaryItem(value: unknown) {
  const item = value as SummaryItemDto | null;
  if (!item || typeof item !== "object" || (item.title !== null && typeof item.title !== "string") || typeof item.recordedDate !== "string" || !isCalendarDate(item.recordedDate)) return invalidResponse();
  return { diaryId: responseId(item.diaryId), title: item.title as string | null, recordedDate: item.recordedDate, raw: item };
}
export function mapDiarySummary(value: unknown, petId: string): DiarySummary {
  const dto = value as SummaryDto | null;
  if (!dto || typeof dto !== "object" || responseId(dto.petId) !== petId || typeof dto.today !== "string" || !isCalendarDate(dto.today)
    || !Number.isSafeInteger(dto.count) || (dto.count as number) < 0 || !Array.isArray(dto.photos) || dto.photos.length > 3 || !Array.isArray(dto.onThisDay) || dto.onThisDay.length > 3) return invalidResponse();
  return {
    petId, today: dto.today, count: dto.count as number,
    photos: dto.photos.map((value) => {
      const { raw, ...item } = summaryItem(value);
      return { ...item, thumbnailUrl: summaryThumbnail(raw.thumbnailUrl, petId, item.diaryId, true) as string };
    }),
    onThisDay: dto.onThisDay.map((value) => {
      const { raw, ...item } = summaryItem(value);
      if (!Number.isSafeInteger(raw.yearsAgo) || (raw.yearsAgo as number) < 1) return invalidResponse();
      return { ...item, yearsAgo: raw.yearsAgo as number, thumbnailUrl: summaryThumbnail(raw.thumbnailUrl, petId, item.diaryId, false) };
    }),
  };
}

/** 공통 서버 아이 경계 제공 후 화면에 연결한다. 인증·저장·데모 fallback은 하지 않는다. */
export function createDiaryReadApi(http: ApiClient) {
  return {
    /** 일상 홈의 다이어리 요약(#692-R1). 0건도 200이라 실패와 헷갈리지 않는다 */
    async summary(pet: string, signal?: AbortSignal): Promise<DiarySummary> {
      const petId = inputId(pet);
      return mapDiarySummary(await http.get(`/diaries/summary?petId=${petId}`, signal), petId);
    },
    async list(input: { petId: string; date?: string; page?: number; size?: number; authorMemberId?: string }, signal?: AbortSignal): Promise<DiaryReadPage> {
      const petId = inputId(input.petId), page = input.page ?? 0, size = input.size ?? 9;
      if (!Number.isInteger(page) || page < 0 || !Number.isInteger(size) || size < 1 || size > 100 || (input.date !== undefined && !isCalendarDate(input.date)))
        throw new ApplicationError("VALIDATION", "일기 날짜와 페이지를 확인해 주세요.");
      const query = new URLSearchParams({ petId });
      if (input.authorMemberId !== undefined) query.set("authorMemberId", inputId(input.authorMemberId));
      query.set("page", String(page));
      query.set("size", String(size));
      if (input.date !== undefined) query.set("date", input.date);
      const dto = await http.get<Omit<DiaryReadPage, "items"> & { items: EntryDto[] }>(`/diaries?${query}`, signal);
      if (!dto || !Array.isArray(dto.items) || dto.page !== page || dto.size !== size || !Number.isSafeInteger(dto.totalElements) || dto.totalElements < 0 || !Number.isSafeInteger(dto.totalPages) || dto.totalPages < 0) return invalidResponse();
      return { ...dto, items: dto.items.map((item) => mapEntry(item, petId)) };
    },
    async get(pet: string, diary: string): Promise<DiaryReadEntry> {
      const petId = inputId(pet), diaryId = inputId(diary);
      return mapEntry(await http.get<EntryDto>(`/diaries/${diaryId}?petId=${petId}`), petId, diaryId);
    },
    async calendar(pet: string, month: string): Promise<DiaryReadCalendar> {
      const petId = inputId(pet);
      if (!isCalendarMonth(month)) throw new ApplicationError("VALIDATION", "올바른 달을 선택해 주세요.");
      const dto = await http.get<Omit<DiaryReadCalendar, "petId"> & { petId: Id }>(`/diaries/calendar?petId=${petId}&month=${month}`);
      if (!dto || responseId(dto.petId) !== petId || dto.month !== month || !Array.isArray(dto.days) || dto.days.some((day) => !isCalendarDate(day.date) || day.date.slice(0, 7) !== month || !Number.isSafeInteger(day.count) || day.count < 0)) return invalidResponse();
      return { ...dto, petId };
    },
  };
}

/** 아이 단위 403 여부는 목록/월 집계·공통 접근 확인 호출부가 명시한다. */
export function classifyDiaryReadFailure(cause: unknown, petAccessResponse = false): DiaryReadFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "session-lost";
    if (cause.status === 403 && petAccessResponse) return "pet-access-lost";
  }
  return "request-failed";
}

/** 화면에는 HTTP 구현 대신 조회 오류 코드와 기록 없음 여부만 전달한다. */
export function diaryReadError(cause: unknown): { error: string; notFound: boolean } {
  return {
    error: cause instanceof ApplicationError ? cause.code : "REQUEST_FAILED",
    notFound: cause instanceof ApiError && cause.status === 404,
  };
}
