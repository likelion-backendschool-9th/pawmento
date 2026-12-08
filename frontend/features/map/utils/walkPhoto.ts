// 산책 사진을 보내기 전에 줄일 크기와 받을 파일을 정한다 (#1007-R6). 서버가 긴 변 1280px JPEG로 저장하므로 같은 크기로 맞춘다.

export const WALK_PHOTO_MAX_BYTES = 15 * 1024 * 1024;
export const WALK_PHOTO_MAX_SIDE = 1280;
// 서버가 받는 한도(2MB). 줄인 사진이 이를 넘으면 품질을 낮춰 다시 만든다
export const WALK_PHOTO_UPLOAD_BYTES = 2 * 1024 * 1024;
export const WALK_PHOTO_ACCEPT = "image/jpeg,image/png,image/heic,image/heif";

const TYPES = new Set(["image/jpeg", "image/jpg", "image/png", "image/heic", "image/heif", ""]);

export function walkPhotoProblem(file: { type: string; size: number }) {
  if (!file.size || file.size > WALK_PHOTO_MAX_BYTES) return "15MB 이하의 사진을 선택해 주세요.";
  if (!TYPES.has(file.type.toLowerCase())) return "사진을 읽지 못했어요. 다른 사진을 선택해 주세요.";
  return null;
}

// 비율을 지키며 긴 변을 1280px 이하로 줄인다. 작은 사진은 크기를 그대로 둔다
export function walkPhotoSize(width: number, height: number) {
  const scale = Math.min(1, WALK_PHOTO_MAX_SIDE / Math.max(width, height));
  return { width: Math.max(1, Math.round(width * scale)), height: Math.max(1, Math.round(height * scale)) };
}
