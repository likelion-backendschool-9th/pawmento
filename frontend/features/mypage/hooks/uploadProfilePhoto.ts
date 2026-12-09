import { mediaFailure, type createMediaUploadApi } from "../../media/api/mediaUploadApi.ts";
import { preparePhoto } from "../../media/hooks/preparePhoto.ts";

type ProfileMediaApi = ReturnType<typeof createMediaUploadApi>;

const POLL_MS = 1_500;
const POLL_TIMEOUT_MS = 120_000;

// 피드 프로필 사진을 올리고 검사가 끝나면 사진 id를 돌려준다 (#1096).
// 커뮤니티 글 사진(usePostPhotos)과 같은 흐름이다: 정리(위치 제거) → 업로드 → READY까지 기다리기
export async function uploadProfilePhoto(api: ProfileMediaApi, file: File): Promise<string> {
  const prepared = await preparePhoto(file);
  let assetId: string | null = null;
  try {
    let asset = await api.create(null, prepared);
    assetId = asset.assetId;
    asset = await api.upload(null, assetId, prepared);
    const deadline = Date.now() + POLL_TIMEOUT_MS;
    while (asset.status === "UPLOADING" || asset.status === "PROCESSING") {
      if (Date.now() > deadline) throw Error("사진 검사 시간 초과");
      await new Promise((resolve) => setTimeout(resolve, POLL_MS));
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
