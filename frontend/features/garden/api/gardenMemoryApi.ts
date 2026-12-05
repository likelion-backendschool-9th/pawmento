import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { isCalendarDate } from "../../../lib/calendar.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { GardenMemoryExclude, GardenMemoryResult, ServerGardenMemory } from "../types/GardenMemory.ts";

type Json = Record<string, unknown>;
function invalid(): never { throw new ApplicationError("INVALID_RESPONSE", "기억을 확인하지 못했어요. 다시 불러와 주세요."); }
function object(value: unknown): Json { if (!value || typeof value !== "object" || Array.isArray(value)) return invalid(); return value as Json; }
function id(value: unknown): string {
  if ((typeof value !== "string" && typeof value !== "number") || !/^[1-9]\d*$/.test(String(value)) || !Number.isSafeInteger(Number(value))) return invalid();
  return String(value);
}

// 썸네일은 그 기록 상세의 첨부와 같은 인증 경로만 받는다
function thumbnail(value: unknown, type: ServerGardenMemory["type"], memoryId: string, petId: string) {
  if (value === null) return null;
  const parent = type === "DIARY" ? "diaries" : "questions/answers";
  if (typeof value !== "string" || !new RegExp(`^/api/v1/${parent}/${memoryId}/attachments/[1-9]\\d*/thumbnail\\?petId=${petId}$`).test(value)) return invalid();
  return value;
}
export function mapGardenMemory(value: unknown, petId: string): GardenMemoryResult {
  const r = object(value);
  if (!Number.isSafeInteger(r.candidates) || (r.candidates as number) < 0) return invalid();
  // 후보가 있어도 고른 기억이 그 사이에 지워지면 memory가 null일 수 있다
  if (r.memory === null) return { candidates: r.candidates as number, memory: null };
  const m = object(r.memory);
  if (m.type !== "DIARY" && m.type !== "QUESTION_ANSWER") return invalid();
  const type = m.type, memoryId = id(m.id);
  const mode = type === "DIARY" ? (m.mode === null ? null : invalid()) : (m.mode === "ACTIVE" || m.mode === "GARDEN" ? m.mode : invalid());
  if ((m.title !== null && typeof m.title !== "string") || typeof m.excerpt !== "string" || typeof m.authorName !== "string"
    || typeof m.date !== "string" || !isCalendarDate(m.date) || typeof m.hasAudio !== "boolean" || r.candidates === 0) return invalid();
  return { candidates: r.candidates as number, memory: {
    type, id: memoryId, mode, title: m.title as string | null, excerpt: m.excerpt, authorName: m.authorName, date: m.date,
    thumbnailUrl: thumbnail(m.thumbnailUrl, type, memoryId, petId), hasAudio: m.hasAudio,
  } };
}

export function createGardenMemoryApi(http: ApiClient) {
  return {
    /** 그 아이의 다이어리·질문 답변 중 하나를 무작위로 받는다. 방금 받은 항목은 exclude로 보내 후보가 2개 이상이면 빠진다 */
    async random(pet: string, exclude?: GardenMemoryExclude | null, signal?: AbortSignal): Promise<GardenMemoryResult> {
      const petId = id(pet), query = new URLSearchParams({ petId });
      if (exclude) { query.set("excludeType", exclude.type); query.set("excludeId", id(exclude.id)); }
      return mapGardenMemory(await http.get(`/garden/memories/random?${query}`, signal), petId);
    },
  };
}
