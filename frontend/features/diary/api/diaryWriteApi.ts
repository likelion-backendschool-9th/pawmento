import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { inputId, mapEntry, type EntryDto } from "./diaryReadApi.ts";
import type { DiaryDraft } from "../utils/diaryWriteView.ts";

function versionValue(version: number) {
  if (!Number.isSafeInteger(version) || version < 0) throw new ApplicationError("VALIDATION", "기록을 다시 확인해 주세요.");
  return version;
}
// 위치·작성자는 보내지 않는다. 첨부는 명시적으로 편집한 경우에만 최종 목록을 보낸다.
function fields(draft: DiaryDraft, attachments?: string[]) {
  const attachmentIds = attachments?.map(id => {
    const value = Number(inputId(id));
    if (!Number.isSafeInteger(value)) throw new ApplicationError("VALIDATION", "파일 ID를 안전하게 전송할 수 없어요.");
    return value;
  });
  if (attachmentIds && (attachmentIds.length > 5 || new Set(attachmentIds).size !== attachmentIds.length)) throw new ApplicationError("VALIDATION", "첨부 파일을 확인해 주세요.");
  return { title: draft.title, content: draft.content, recordedDate: draft.recordedDate, ...(attachmentIds !== undefined ? { attachmentIds } : {}) };
}
export function createDiaryWriteApi(http: ApiClient) {
  return {
    async create(pet: string, draft: DiaryDraft, attachments?: string[]) {
      const petId = inputId(pet);
      return mapEntry(await http.post<EntryDto>(`/diaries?petId=${petId}`, fields(draft, attachments)), petId);
    },
    async edit(pet: string, diary: string, version: number, draft: DiaryDraft, attachments?: string[]) {
      const petId = inputId(pet), diaryId = inputId(diary);
      return mapEntry(await http.patch<EntryDto>(`/diaries/${diaryId}?petId=${petId}`, { ...fields(draft, attachments), version: versionValue(version) }), petId, diaryId);
    },
    async delete(pet: string, diary: string, version: number) {
      await http.delete(`/diaries/${inputId(diary)}?petId=${inputId(pet)}&version=${versionValue(version)}`);
    },
  };
}
export type DiaryWriteFailure = "unauthorized" | "forbidden" | "missing" | "conflict" | "invalid" | "unknown" | "failed";
export function diaryWriteFailure(cause: unknown, operation: "create" | "edit" | "delete"): DiaryWriteFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "unauthorized";
    if (cause.status === 403) return "forbidden";
    if (cause.status === 404) return "missing";
    if (cause.status === 409) return "conflict";
    if (cause.status === 400) return "invalid";
    if (cause.status >= 500 && operation !== "delete") return "unknown";
    return "failed";
  }
  if (cause instanceof ApplicationError && cause.code === "VALIDATION") return "invalid";
  return operation !== "delete" ? "unknown" : "failed";
}
