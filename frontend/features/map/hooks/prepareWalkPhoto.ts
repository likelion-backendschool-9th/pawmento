import { walkPhotoDecodeProblem, walkPhotoSize, WALK_PHOTO_UNREADABLE, WALK_PHOTO_UPLOAD_BYTES } from "../utils/walkPhoto";

// 고른 사진을 긴 변 1280px JPEG로 다시 그려 data URL로 돌려준다 (#1007-S13).
// 픽셀만 새로 그리므로 촬영 위치 같은 원본 정보(EXIF)는 남지 않고, 방향은 그릴 때 바로 세운다
export async function prepareWalkPhoto(file: File): Promise<string> {
  let bitmap: ImageBitmap;
  try { bitmap = await createImageBitmap(file, { imageOrientation: "from-image" }); }
  catch { throw new Error(walkPhotoDecodeProblem(file)); }
  const canvas = document.createElement("canvas");
  try {
    const size = walkPhotoSize(bitmap.width, bitmap.height);
    canvas.width = size.width;
    canvas.height = size.height;
    const context = canvas.getContext("2d");
    if (!context) throw new Error(WALK_PHOTO_UNREADABLE);
    context.fillStyle = "#ffffff";
    context.fillRect(0, 0, size.width, size.height);
    context.drawImage(bitmap, 0, 0, size.width, size.height);
    for (const quality of [0.86, 0.72, 0.6]) {
      const url = canvas.toDataURL("image/jpeg", quality);
      if (url.startsWith("data:image/jpeg") && (url.length - url.indexOf(",") - 1) * 0.75 <= WALK_PHOTO_UPLOAD_BYTES) return url;
    }
    throw new Error(WALK_PHOTO_UNREADABLE);
  } finally {
    bitmap.close();
    canvas.width = 0;
    canvas.height = 0;
  }
}
