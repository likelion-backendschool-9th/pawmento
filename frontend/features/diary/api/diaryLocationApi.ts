import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { DiaryLocationCandidate, DiaryLocationCandidateQuery } from "../types/DiaryLocation.ts";
import { attachmentValues, inputId, jsonId, versionValue } from "./diaryRequestValues.ts";
import { coordinate, invalidLocationResponse } from "./diaryLocationValues.ts";

export function createDiaryLocationApi(http: ApiClient) {
  return {
    async candidate(query: DiaryLocationCandidateQuery, signal?: AbortSignal): Promise<DiaryLocationCandidate> {
      const petId = inputId(query.petId), attachmentIds = attachmentValues(query.attachmentIds);
      if ((query.diaryId !== undefined) !== (query.version !== undefined)) throw new ApplicationError("VALIDATION", "편집 중인 기록과 버전을 함께 확인해 주세요.");
      const edit = query.diaryId === undefined ? {} : { diaryId: jsonId(query.diaryId), version: versionValue(query.version!) };
      const dto = await http.post<unknown>(`/diaries/location-candidates?petId=${petId}`, { attachmentIds, ...edit }, signal);
      if (!dto || typeof dto !== "object" || Array.isArray(dto)) return invalidLocationResponse();
      const d = dto as Record<string, unknown>;
      if (d.sourceAssetId === null && d.latitude === null && d.longitude === null) return null;
      if (!coordinate(d.latitude, 90) || !coordinate(d.longitude, 180) || (typeof d.sourceAssetId !== "number" && typeof d.sourceAssetId !== "string")) return invalidLocationResponse();
      let sourceAssetId: string;
      try { sourceAssetId = inputId(d.sourceAssetId); } catch { return invalidLocationResponse(); }
      if (!attachmentIds.some(id => String(id) === sourceAssetId)) return invalidLocationResponse();
      return { sourceAssetId, latitude: d.latitude, longitude: d.longitude };
    },
    async revoke(petId: string, assetId: string, signal?: AbortSignal) {
      return http.postEmpty(`/diaries/location-consents/${inputId(assetId)}/revoke?petId=${inputId(petId)}`, { signal, omitBody: true, expectedStatus: 204 });
    },
  };
}
export type DiaryLocationFailure = "unauthorized" | "forbidden" | "missing" | "conflict" | "invalid" | "unknown";
/** 403은 개별 위치 요청 실패다. 아이 전체 접근 상실로 단정하지 않는다. */
export function diaryLocationFailure(cause: unknown): DiaryLocationFailure {
  if (cause instanceof ApiError) {
    const failures = { 400: "invalid", 401: "unauthorized", 403: "forbidden", 404: "missing", 409: "conflict" } as const;
    return failures[cause.status as keyof typeof failures] ?? "unknown";
  }
  return cause instanceof ApplicationError && cause.code === "VALIDATION" ? "invalid" : "unknown";
}
