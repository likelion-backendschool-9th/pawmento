// 산책 사진을 보내기 전에 줄일 크기와 받을 파일을 정한다 (#1007-R6). 서버가 긴 변 1280px JPEG로 저장하므로 같은 크기로 맞춘다.

export const WALK_PHOTO_MAX_BYTES = 15 * 1024 * 1024;
export const WALK_PHOTO_MAX_SIDE = 1280;
// 서버가 받는 한도(2MB). 줄인 사진이 이를 넘으면 품질을 낮춰 다시 만든다
export const WALK_PHOTO_UPLOAD_BYTES = 2 * 1024 * 1024;
// HEIC를 목록에 넣지 않는다. iPhone은 HEIC 사진을 고를 때 JPEG로 바꿔 넘기고(목록에 HEIC가 있으면 원본을 넘긴다),
// Chrome·Firefox는 HEIC 원본을 그리지 못해서다(#1007-S12)
export const WALK_PHOTO_ACCEPT = "image/jpeg,image/png";
export const WALK_PHOTO_UNREADABLE = "사진을 읽지 못했어요. 다른 사진을 선택해 주세요.";
export const WALK_PHOTO_HEIC_UNSUPPORTED = "이 브라우저에서는 HEIC 사진을 열 수 없어요. JPG로 바꾸거나 카메라 설정에서 '높은 호환성'으로 찍은 사진을 선택해 주세요.";

const TYPES = new Set(["image/jpeg", "image/jpg", "image/png", "image/heic", "image/heif", ""]);

export function walkPhotoProblem(file: { type: string; size: number }) {
  if (!file.size || file.size > WALK_PHOTO_MAX_BYTES) return "15MB 이하의 사진을 선택해 주세요.";
  if (!TYPES.has(file.type.toLowerCase())) return WALK_PHOTO_UNREADABLE;
  return null;
}

// 사진을 그리지 못했을 때의 문구. HEIC 원본은 브라우저가 열지 못한 것이라 JPG로 바꾸는 방법을 알린다(#1007-S12)
export function walkPhotoDecodeProblem(file: { type: string; name?: string }) {
  const heic = /^image\/hei[cf]$/i.test(file.type) || /\.hei[cf]$/i.test(file.name ?? "");
  return heic ? WALK_PHOTO_HEIC_UNSUPPORTED : WALK_PHOTO_UNREADABLE;
}

// 비율을 지키며 긴 변을 1280px 이하로 줄인다. 작은 사진은 크기를 그대로 둔다
export function walkPhotoSize(width: number, height: number) {
  const scale = Math.min(1, WALK_PHOTO_MAX_SIDE / Math.max(width, height));
  return { width: Math.max(1, Math.round(width * scale)), height: Math.max(1, Math.round(height * scale)) };
}
