import { mediaFailure, type createMediaUploadApi } from "../../media/api/mediaUploadApi.ts";
import { preparePhoto } from "../../media/hooks/preparePhoto.ts";

export type ProfileMediaApi = Pick<ReturnType<typeof createMediaUploadApi>, "create" | "upload" | "get" | "cancel">;

// 테스트에서 시계·대기·사진 정리를 바꿔 끼울 수 있게 받는다
export type UploadProfilePhotoOptions = {
  prepare?: (file: File) => Promise<File>;
  now?: () => number;
  sleep?: (ms: number) => Promise<void>;
};

const POLL_MS = 1_500;
const POLL_TIMEOUT_MS = 120_000;

// 피드 프로필 사진을 올리고 검사가 끝나면 사진 id를 돌려준다 (#1096).
// 커뮤니티 글 사진(usePostPhotos)과 같은 흐름이다: 정리(위치 제거) → 업로드 → READY까지 기다리기
export async function uploadProfilePhoto(
  api: ProfileMediaApi,
  file: File,
  {
    prepare = preparePhoto,
    now = Date.now,
    sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms)),
  }: UploadProfilePhotoOptions = {},
): Promise<string> {
  const prepared = await prepare(file);
  let assetId: string | null = null;
  try {
    let asset = await api.create(null, prepared);
    assetId = asset.assetId;
    asset = await api.upload(null, assetId, prepared);
    const deadline = now() + POLL_TIMEOUT_MS;
    while (asset.status === "UPLOADING" || asset.status === "PROCESSING") {
      if (now() > deadline) throw Error("사진 검사 시간 초과");
      await sleep(POLL_MS);
      asset = await api.get(null, assetId, undefined, "IMAGE");
    }
    if (asset.status !== "READY") throw Error(`사진 업로드 결과 상태: ${asset.status}`);
    return assetId;
  } catch (cause) {
    // 실패한 사진은 프로필에 붙지 않으니 바로 정리를 요청한다
    if (assetId) void api.cancel(null, assetId).catch(() => undefined);
    // 화면과 훅은 HTTP 클라이언트를 직접 가져오지 않는다(#52-S9). 서버가 이유를 준 실패만 그 문구를 쓴다
    const failure = mediaFailure(cause);
    throw Error(failure.uncertain ? "사진을 올리지 못했어요. 다시 시도해 주세요." : failure.message);
  }
}

export type ProfilePhotoDraft = {
  avatarFile?: File;
  coverFile?: File;
  avatarAssetId?: string | null;
  coverAssetId?: string | null;
};

// 저장할 두 사진 id를 정한다 (#1096 리뷰). 새로 고른 파일만 올리고, 바꾸지 않은 사진은 지금 id를 그대로 쓴다.
// 올린 파일의 id는 uploaded에 남겨, 뒤 단계(다른 사진, PATCH)가 실패해 다시 저장할 때 같은 파일을 또 올리지 않는다
export async function profilePhotoIds(
  draft: ProfilePhotoDraft,
  uploaded: Map<File, string>,
  upload: (file: File) => Promise<string>,
): Promise<{ avatarAssetId: string | null; coverAssetId: string | null }> {
  async function idFor(file: File | undefined, current: string | null | undefined) {
    if (!file) return current ?? null;
    const reused = uploaded.get(file);
    if (reused) return reused;
    const assetId = await upload(file);
    uploaded.set(file, assetId);
    return assetId;
  }
  const avatarAssetId = await idFor(draft.avatarFile, draft.avatarAssetId);
  const coverAssetId = await idFor(draft.coverFile, draft.coverAssetId);
  return { avatarAssetId, coverAssetId };
}

// 올렸지만 프로필에 붙이지 못한 사진을 정리한다. 편집을 닫거나 다른 사진으로 바꿔 저장했을 때 부른다 (#1096 리뷰)
export function cancelUnusedProfilePhotos(
  api: Pick<ProfileMediaApi, "cancel">,
  uploaded: Map<File, string>,
  used: ReadonlyArray<string | null> = [],
) {
  for (const assetId of uploaded.values()) {
    if (!used.includes(assetId)) void api.cancel(null, assetId).catch(() => undefined);
  }
  uploaded.clear();
}
