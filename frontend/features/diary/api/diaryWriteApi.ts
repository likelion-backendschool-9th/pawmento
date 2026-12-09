import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { mapEntry, type EntryDto } from "./diaryReadApi.ts";
import type { DiaryDraft } from "../utils/diaryWriteView.ts";

import { inputId, jsonId, attachmentValues, versionValue } from "./diaryRequestValues.ts";
import { locationValue } from "./diaryLocationValues.ts";
import type { DiaryLocationCandidate, DiaryLocationInput } from "../types/DiaryLocation.ts";

// 생략은 유지, NONE은 명시적 해제다. 작성자와 초안의 임의 필드는 보내지 않는다.
function fields(draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput) {
  const attachmentIds = attachments === undefined ? undefined : attachmentValues(attachments);
  const value = locationValue(location);
  return { title: draft.title, content: draft.content, recordedDate: draft.recordedDate, ...(attachmentIds !== undefined ? { attachmentIds } : {}), ...(value !== undefined ? { location: value } : {}) };
}
export type DiarySharePreview = {
  token: string | null;
  recipients: { memberId: number; nickname: string | null; tag: string | null }[];
};

export function createDiaryWriteApi(http: ApiClient) {
  return {
    async locationWritePolicy() {
      const policy = await http.get<{ accountBased: boolean }>("/diaries/location-write-proof");
      if (typeof policy?.accountBased !== "boolean")
        throw new ApplicationError("INVALID_RESPONSE", "일기 위치 공유 정책을 불러오지 못했어요.");
      return policy.accountBased;
    },
    async locationWriteProof(pet: string) {
      const proof = await http.post<{ accountBased: boolean; memberId: string; token: string | null }>(
        `/diaries/location-write-proof?petId=${inputId(pet)}`, {},
      );
      if (typeof proof?.memberId !== "string" || typeof proof.accountBased !== "boolean" ||
        (proof.accountBased ? typeof proof.token !== "string" || !proof.token : proof.token !== null))
        throw new ApplicationError("INVALID_RESPONSE", "일기 위치 저장 확인값을 불러오지 못했어요.");
      return proof;
    },
    async sharePreview(pet: string) {
      return http.post<DiarySharePreview>(`/diaries/location-share-preview?petId=${inputId(pet)}`, {});
    },
    async create(pet: string, draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput, locationShareToken?: string, confirmedCandidate?: DiaryLocationCandidate, locationWriteProof?: string) {
      const petId = inputId(pet);
      const locationShareCandidate = location?.mode === "AUTO" && locationShareToken && confirmedCandidate
        ? { sourceAssetId: jsonId(confirmedCandidate.sourceAssetId), latitude: confirmedCandidate.latitude, longitude: confirmedCandidate.longitude }
        : undefined;
      return mapEntry(await http.post<EntryDto>(`/diaries?petId=${petId}`, { ...fields(draft, attachments, location), locationShareToken, locationShareCandidate, locationWriteProof }), petId);
    },
    async edit(pet: string, diary: string, version: number, draft: DiaryDraft, attachments?: string[], location?: DiaryLocationInput, locationShareToken?: string, locationWriteProof?: string) {
      const petId = inputId(pet), diaryId = inputId(diary);
      return mapEntry(await http.patch<EntryDto>(`/diaries/${diaryId}?petId=${petId}`, { ...fields(draft, attachments, location), locationShareToken, locationWriteProof, version: versionValue(version) }), petId, diaryId);
    },
    async delete(pet: string, diary: string, version: number) {
      await http.delete(`/diaries/${inputId(diary)}?petId=${inputId(pet)}&version=${versionValue(version)}`);
    },
  };
}
export type DiaryWriteFailure = "unauthorized" | "forbidden" | "location-consent" | "location-share-conflict" | "location-proof" | "missing" | "conflict" | "invalid" | "unknown" | "failed";
export function diaryWriteFailure(cause: unknown, operation: "create" | "edit" | "delete"): DiaryWriteFailure {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "unauthorized";
    // 위치를 붙여 저장하려는데 회원의 위치정보 동의가 없다. 입력을 지키고 동의 시트를 띄운다(#678-S6)
    if (cause.code === "LOCATION_CONSENT_REQUIRED") return "location-consent";
    if (cause.status === 403) return "forbidden";
    if (cause.status === 404) return "missing";
    if (cause.code === "DIARY_LOCATION_WRITE_PROOF_REQUIRED") return "location-proof";
    if (cause.code === "DIARY_LOCATION_SHARE_CONFLICT") return "location-share-conflict";
    if (cause.status === 409) return "conflict";
    if (cause.status === 400) return "invalid";
    if (cause.status >= 500 && operation !== "delete") return "unknown";
    return "failed";
  }
  if (cause instanceof ApplicationError && cause.code === "VALIDATION") return "invalid";
  return operation !== "delete" ? "unknown" : "failed";
}
