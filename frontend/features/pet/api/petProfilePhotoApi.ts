import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { createApiClient } from "../../../lib/http/apiClient.ts";

type UploadStatus = {
  assetId: number;
  status: string;
};

export function createPetProfilePhotoApi(send: typeof fetch = fetch) {
  const http = createApiClient({ fetch: send });
  const photoPath = (petId: string) => `/pets/${encodeURIComponent(petId)}/profile-photo`;
  const mediaQuery = (petId: string) => `?petId=${encodeURIComponent(petId)}`;

  return {
    create(petId: string, file: File) {
      return http.post<UploadStatus>(`/media/uploads${mediaQuery(petId)}`, {
        purpose: "PET_PROFILE",
        filename: file.name,
        mimeType: file.type,
        sizeBytes: file.size,
        locationConsent: { granted: false },
      });
    },

    async upload(petId: string, assetId: number, file: File) {
      const body = new FormData();
      body.append("file", file);
      const response = await send(`/api/v1/media/${assetId}/content${mediaQuery(petId)}`, {
        method: "POST",
        credentials: "include",
        headers: { Accept: "application/json", "X-Pawmento-Upload": "1" },
        body,
      });
      if (!response.ok) {
        const error: { message?: string } | null = await response.json().catch(() => null);
        const code = response.status === 401 ? "UNAUTHORIZED" : "PHOTO_UPLOAD_FAILED";
        throw new ApplicationError(code, error?.message || "사진을 전송하지 못했어요. 다시 시도해 주세요.");
      }
    },

    status(petId: string, assetId: number) {
      return http.get<UploadStatus>(`/media/${assetId}${mediaQuery(petId)}`);
    },

    async connect(petId: string, assetId: number) {
      await http.put(photoPath(petId), { assetId });
    },

    remove(petId: string) {
      return http.delete(photoPath(petId));
    },
  };
}
