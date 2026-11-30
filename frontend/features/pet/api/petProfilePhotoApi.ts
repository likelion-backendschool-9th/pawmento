import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, createApiClient } from "../../../lib/http/apiClient.ts";

type UploadStatus = {
  assetId: number;
  status: string;
};

export function createPetProfilePhotoApi(
  send: typeof fetch = fetch,
  signal?: AbortSignal,
  timeoutMs = 30_000,
) {
  const photoPath = (petId: string) => `/pets/${encodeURIComponent(petId)}/profile-photo`;
  const mediaQuery = (petId: string) => `?petId=${encodeURIComponent(petId)}`;

  async function request<T>(operation: (fetchWithSignal: typeof fetch) => Promise<T>): Promise<T> {
    signal?.throwIfAborted();
    const controller = new AbortController();
    const abortRequest = () => controller.abort(signal?.reason);
    signal?.addEventListener("abort", abortRequest, { once: true });
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const result = await operation((url, init) => send(url, { ...init, signal: controller.signal }));
      controller.signal.throwIfAborted();
      return result;
    } catch (cause) {
      signal?.throwIfAborted();
      if (controller.signal.aborted) {
        throw new ApplicationError("PHOTO_REQUEST_TIMEOUT", "사진 요청 시간이 초과됐어요. 다시 시도해 주세요.");
      }
      throw cause;
    } finally {
      clearTimeout(timer);
      signal?.removeEventListener("abort", abortRequest);
    }
  }

  return {
    create(petId: string, file: File) {
      return request((fetch) => createApiClient({ fetch }).post<UploadStatus>(`/media/uploads${mediaQuery(petId)}`, {
        purpose: "PET_PROFILE",
        filename: file.name,
        mimeType: file.type,
        sizeBytes: file.size,
        locationConsent: { granted: false },
      }));
    },

    upload(petId: string, assetId: number, file: File) {
      return request(async (fetch) => {
        const body = new FormData();
        body.append("file", file);
        const response = await fetch(`/api/v1/media/${assetId}/content${mediaQuery(petId)}`, {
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
      });
    },

    async status(petId: string, assetId: number) {
      try {
        return await request((fetch) => createApiClient({ fetch }).get<UploadStatus>(`/media/${assetId}${mediaQuery(petId)}`));
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 404) return { status: "DELETED" };
        throw cause;
      }
    },

    async connect(petId: string, assetId: number) {
      await request((fetch) => createApiClient({ fetch }).put(photoPath(petId), { assetId }));
    },

    remove(petId: string) {
      return request((fetch) => createApiClient({ fetch }).delete(photoPath(petId)));
    },
  };
}
