import { FILE_BYTES, MAX_PIXELS, inspectPhoto } from "../utils/photoInput.ts";

async function decodePhoto(source: Blob): Promise<ImageBitmap> {
  try { return await createImageBitmap(source, { imageOrientation: "from-image" }); }
  catch { throw Error("사진을 안전하게 처리하지 못했어요. 다른 사진을 선택해 주세요."); }
}

/** 픽셀만 새 파일에 인코딩한다. 미동의 경로는 실패 시 원본으로 대체하지 않는다. 명시적 동의만 원본 바이트를 보존한다. */
export async function preparePhoto(file: File, useLocation = false): Promise<File> {
  if (file.size > FILE_BYTES || !file.size) throw Error("파일당 최대 15MB까지 추가할 수 있어요.");
  const input = inspectPhoto(await file.arrayBuffer(), true);
  const declared = file.type === "image/jpg" ? "image/jpeg" : file.type;
  if (declared && declared !== input.mime) throw Error("사진 형식을 확인해 주세요.");
  const bitmap = await decodePhoto(input.mpf ? new Blob([input.mpf.primary], { type: input.mime }) : file);
  if (input.mpf) {
    try {
      const auxiliary = await decodePhoto(new Blob([input.mpf.auxiliary], { type: input.mime }));
      try {
        if (bitmap.width * bitmap.height + auxiliary.width * auxiliary.height > MAX_PIXELS)
          throw Error("사진은 4천만 픽셀 이하로 선택해 주세요.");
      } finally { auxiliary.close(); }
    } catch (error) {
      bitmap.close();
      throw error;
    }
  }
  // 디코딩 크기까지 확인한 뒤에만 동의 원본을 전송 대상으로 확정한다.
  if (useLocation) {
    try {
      if (bitmap.width * bitmap.height > MAX_PIXELS) throw Error("사진은 4천만 픽셀 이하로 선택해 주세요.");
      return new File([file], file.name, { type: input.mime });
    } finally { bitmap.close(); }
  }
  const canvas = document.createElement("canvas");
  try {
    if (bitmap.width * bitmap.height > MAX_PIXELS) throw Error("사진은 4천만 픽셀 이하로 선택해 주세요."); canvas.width = bitmap.width; canvas.height = bitmap.height;
    const context = canvas.getContext("2d"); if (!context) throw Error("사진을 안전하게 처리하지 못했어요.");
    context.drawImage(bitmap, 0, 0);
    const mime = input.mime === "image/jpeg" ? "image/jpeg" : "image/png";
    const blob = await new Promise<Blob>((resolve, reject) => canvas.toBlob(b => b ? resolve(b) : reject(Error("사진 위치 정보를 제거하지 못했어요.")), mime, 0.95));
    if (blob.type !== mime || !blob.size || blob.size > FILE_BYTES) throw Error("처리한 사진이 15MB를 넘거나 형식을 확인할 수 없어요.");
    inspectPhoto(await blob.arrayBuffer());
    const name = [...file.name.replace(/\.[^.]*$/, "")].slice(0, 100).join("") || "photo";
    return new File([blob], `${name}.${mime === "image/jpeg" ? "jpg" : "png"}`, { type: mime });
  } finally { canvas.width = 0; canvas.height = 0; bitmap.close(); }
}
