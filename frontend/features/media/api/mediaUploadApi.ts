import { PHOTO_LOCATION_POLICY_VERSION } from "../types/PhotoLocationConsent.ts";
import { ApiError, type MultipartApiClient } from "../../../lib/http/apiClient.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { mediaStatuses, type MediaUpload, type AttachmentPurpose } from "../types/MediaUpload.ts";

function id(value: unknown): string {
  if ((typeof value !== "string" && typeof value !== "number") || (typeof value === "number" && !Number.isSafeInteger(value)) || !/^[1-9]\d*$/.test(String(value))) throw new ApplicationError("VALIDATION", "파일 정보를 확인해 주세요.");
  return String(value);
}

function requestPetId(pet: string | null, purpose: AttachmentPurpose): string | null {
  if (purpose !== "COMMUNITY_POST_ATTACHMENT") return id(pet);
  if (pet != null) throw new ApplicationError("VALIDATION", "파일 정보를 확인해 주세요.");
  return null;
}

function petQuery(petId: string | null): string {
  return petId === null ? "" : `?petId=${petId}`;
}

function map(dto: unknown, petId: string | null, assetId?: string, expectedType?: MediaUpload["type"], purpose: AttachmentPurpose = "DIARY_ATTACHMENT"): MediaUpload {
  try {
    const d = dto as Record<string, unknown>;
    const asset = id(d.assetId);
    const responsePetId = d.petId === null ? null : id(d.petId);
    if (
      responsePetId !== petId ||
      (assetId && assetId !== asset) ||
      d.purpose !== purpose ||
      (expectedType && d.type !== expectedType) ||
      !["IMAGE", "AUDIO"].includes(String(d.type)) ||
      !mediaStatuses.includes(d.status as MediaUpload["status"]) ||
      typeof d.expiresAt !== "string" ||
      !Number.isFinite(Date.parse(d.expiresAt))
    ) throw Error();
    const query = petQuery(petId);
    for (const [key, suffix] of [["contentPath", "/content"], ["statusPath", ""], ["previewPath", "/preview"], ["thumbnailPath", "/thumbnail"]]) {
      if (d[key] != null && d[key] !== `/api/v1/media/${asset}${suffix}${query}`) throw Error();
    }
    if (d.status === "READY" && ((d.type === "IMAGE" ? !["image/jpeg", "image/png"].includes(String(d.mimeType)) : d.mimeType !== "audio/mp4") || !Number.isSafeInteger(d.sizeBytes) || Number(d.sizeBytes) <= 0 || Number(d.sizeBytes) > 15728640 || (d.type === "AUDIO" && (!Number.isSafeInteger(d.durationMs) || Number(d.durationMs) <= 0 || Number(d.durationMs) > 300000)))) throw Error();
    return { ...d, assetId: asset, petId } as MediaUpload;
  } catch { throw new ApplicationError("INVALID_RESPONSE", "파일 처리 결과를 확인하지 못했어요. 상태를 다시 확인해 주세요."); }
}
export function createMediaUploadApi(http: MultipartApiClient, purpose: AttachmentPurpose = "DIARY_ATTACHMENT") {
  return {
    async create(pet: string | null, file: File, signal?: AbortSignal, useLocation = false) {
      const petId = requestPetId(pet, purpose);
      const isImage = file.type.startsWith("image/");
      const isDiaryPhoto = purpose === "DIARY_ATTACHMENT" && isImage;
      if (useLocation && !isDiaryPhoto) throw new ApplicationError("VALIDATION", "위치 사용은 다이어리 사진에서만 선택할 수 있어요.");
      const body = {
        purpose,
        filename: file.name,
        mimeType: file.type,
        sizeBytes: file.size,
        ...(isDiaryPhoto ? { locationConsent: useLocation ? { granted: true, policyVersion: PHOTO_LOCATION_POLICY_VERSION } : { granted: false } } : {}),
      };
      const response = await http.post(`/media/uploads${petQuery(petId)}`, body, signal);
      return map(response, petId, undefined, isImage ? "IMAGE" : "AUDIO", purpose);
    },
    async upload(pet: string | null, asset: string, file: File, signal?: AbortSignal) {
      const petId = requestPetId(pet, purpose);
      const assetId = id(asset);
      const form = new FormData();
      form.append("file", file);
      const response = await http.postForm(`/media/${assetId}/content${petQuery(petId)}`, form, signal);
      return map(response, petId, assetId, file.type.startsWith("image/") ? "IMAGE" : "AUDIO", purpose);
    },
    async get(pet: string | null, asset: string, signal?: AbortSignal, expectedType?: MediaUpload["type"]) {
      const petId = requestPetId(pet, purpose);
      const assetId = id(asset);
      return map(await http.get(`/media/${assetId}${petQuery(petId)}`, signal), petId, assetId, expectedType, purpose);
    },
    cancel(pet: string | null, asset: string) {
      const assetId = id(asset);
      const petId = requestPetId(pet, purpose);
      return http.delete(`/media/${assetId}${petQuery(petId)}`);
    },
  };
}
export function mediaFailure(cause: unknown) {
  const conflict = cause instanceof ApiError && cause.status === 409;
  if (cause instanceof ApiError && cause.status === 401) return { conflict, expired: true, uncertain: false, message: "로그인이 필요해요." };
  if (cause instanceof ApiError && cause.status === 413) return { conflict, expired: false, uncertain: false, message: "파일당 최대 15MB까지 추가할 수 있어요." };
  if (cause instanceof ApiError && cause.status === 415) return { conflict, expired: false, uncertain: false, message: "지원하지 않는 사진·음성 형식이에요." };
  if (cause instanceof ApiError && cause.status === 403) return { conflict, expired: false, uncertain: false, message: "파일에 접근할 수 없어요. 아이의 접근 권한을 다시 확인해 주세요." };
  return { conflict, expired: false, uncertain: !(cause instanceof ApiError) || cause.status >= 500, message: "파일 처리 결과를 확인하지 못했어요. 상태를 다시 확인해 주세요." };
}
