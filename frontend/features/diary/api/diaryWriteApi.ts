import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { mapEntry, type EntryDto } from "./diaryReadApi.ts";
import type { DiaryDraft } from "../utils/diaryWriteView.ts";

import { inputId, attachmentValues, versionValue } from "./diaryRequestValues.ts";
import { locationValue } from "./diaryLocationValues.ts";
import type { DiaryLocationInput } from "../types/DiaryLocation.ts";

// 생략은 유지, NONE은 명시적 해제다. 작성자와 초안의 임의 필드는 보내지 않는다.
function fields(draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput) {
  const attachmentIds = attachments === undefined ? undefined : attachmentValues(attachments);
  const value = locationValue(location);
  return { title: draft.title, content: draft.content, recordedDate: draft.recordedDate, ...(attachmentIds !== undefined ? { attachmentIds } : {}), ...(value !== undefined ? { location: value } : {}) };
}
export function createDiaryWriteApi(http: ApiClient) {
  return {
    async create(pet: string, draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput) {
      const petId = inputId(pet);
      return mapEntry(await http.post<EntryDto>(`/diaries?petId=${petId}`, fields(draft, attachments, location)), petId);
    },
    async edit(pet: string, diary: string, version: number, draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput) {
      const petId = inputId(pet), diaryId = inputId(diary);
      return mapEntry(await http.patch<EntryDto>(`/diaries/${diaryId}?petId=${petId}`, { ...fields(draft, attachments, location), version: versionValue(version) }), petId, diaryId);
    },
    async delete(pet: string, diary: string, version: number) {
      await http.delete(`/diaries/${inputId(diary)}?petId=${inputId(pet)}&version=${versionValue(version)}`);
    },
  };
}
export type DiaryWriteFailure = "unauthorized" | "forbidden" | "location-consent" | "missing" | "conflict" | "invalid" | "unknown" | "failed";
export function diaryWriteFailure(cause: unknown, operation: "create" | "edit" | "delete"): DiaryWriteFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "unauthorized";
    // 위치를 붙여 저장하려는데 회원의 위치정보 동의가 없다. 입력을 지키고 동의 시트를 띄운다(#678-S6)
    if (cause.code === "LOCATION_CONSENT_REQUIRED") return "location-consent";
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
