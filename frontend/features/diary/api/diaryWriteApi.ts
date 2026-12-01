import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { inputId, mapEntry, type EntryDto } from "./diaryReadApi.ts";
import type { DiaryDraft } from "../utils/diaryWriteView.ts";

function versionValue(version: number) {
  if (!Number.isSafeInteger(version) || version < 0) throw new ApplicationError("VALIDATION", "기록을 다시 확인해 주세요.");
  return version;
}
// 입력 객체 전체를 펼치지 않는다. 첨부·위치·작성자 필드는 항상 생략한다.
function fields(draft: DiaryDraft) { return { title: draft.title, content: draft.content, recordedDate: draft.recordedDate }; }
export function createDiaryWriteApi(http: ApiClient) {
  return {
    async create(pet: string, draft: DiaryDraft) {
      const petId = inputId(pet);
      return mapEntry(await http.post<EntryDto>(`/diaries?petId=${petId}`, fields(draft)), petId);
    },
    async edit(pet: string, diary: string, version: number, draft: DiaryDraft) {
      const petId = inputId(pet), diaryId = inputId(diary);
      return mapEntry(await http.patch<EntryDto>(`/diaries/${diaryId}?petId=${petId}`, { ...fields(draft), version: versionValue(version) }), petId, diaryId);
    },
    async delete(pet: string, diary: string, version: number) {
      await http.delete(`/diaries/${inputId(diary)}?petId=${inputId(pet)}&version=${versionValue(version)}`);
    },
  };
}
export type DiaryWriteFailure = "unauthorized" | "forbidden" | "missing" | "conflict" | "invalid" | "unknown" | "failed";
export function diaryWriteFailure(cause: unknown, creating: boolean): DiaryWriteFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "unauthorized";
    if (cause.status === 403) return "forbidden";
    if (cause.status === 404) return "missing";
    if (cause.status === 409) return "conflict";
    if (cause.status === 400) return "invalid";
    if (cause.status >= 500 && creating) return "unknown";
    return "failed";
  }
  if (cause instanceof ApplicationError && cause.code === "VALIDATION") return "invalid";
  return creating ? "unknown" : "failed";
}
