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
  const mediaQuery = (petId: string | null) => petId === null ? "" : `?petId=${encodeURIComponent(petId)}`;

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
    create(petId: string | null, file: File) {
      return request((fetch) => createApiClient({ fetch }).post<UploadStatus>(`/media/uploads${mediaQuery(petId)}`, {
        purpose: "PET_PROFILE",
        filename: file.name,
        mimeType: file.type,
        sizeBytes: file.size,
        // 사진별 위치 동의는 보내지 않는다. 서버는 이 필드가 오면 400이고, 프로필 사진은 위치를 쓰지 않는다(#678-S1)
      }));
    },

    upload(petId: string | null, assetId: number, file: File) {
      return request(async (fetch) => {
        const body = new FormData();
        body.append("file", file);
        try {
          await createApiClient({ fetch }).postForm<void>(`/media/${assetId}/content${mediaQuery(petId)}`, body);
        } catch (cause) {
          if (!(cause instanceof ApiError)) throw cause;
          const code = cause.status === 401 ? "UNAUTHORIZED" : "PHOTO_UPLOAD_FAILED";
          throw new ApplicationError(code, cause.code === "UNKNOWN" ? "사진을 전송하지 못했어요. 다시 시도해 주세요." : cause.message);
        }
      });
    },

    async status(petId: string | null, assetId: number) {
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
