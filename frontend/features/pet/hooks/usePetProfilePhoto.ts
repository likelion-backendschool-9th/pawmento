import { useEffect, useState } from "react";

import { createPetProfilePhotoApi } from "../api/petProfilePhotoApi";
import {
  maxProfilePhotoPixels,
  profilePhotoExtensions,
  uploadPetProfilePhoto,
  validateProfilePhoto,
} from "../utils/petProfilePhoto";

const api = createPetProfilePhotoApi();

async function photoWithoutLocation(file: File): Promise<File> {
  validateProfilePhoto(file);
  try {
    const bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
    try {
      if (bitmap.width * bitmap.height > maxProfilePhotoPixels) {
        throw new Error("사진의 가로·세로 픽셀 수가 제한을 넘었어요.");
      }
      // 디코딩한 픽셀만 새 파일로 내보내 원본의 EXIF와 GPS 정보를 전달하지 않는다.
      const canvas = document.createElement("canvas");
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      const drawing = canvas.getContext("2d");
      if (!drawing) throw new Error("사진을 변환할 수 없어요.");
      drawing.drawImage(bitmap, 0, 0);
      const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, file.type, 0.92));
      if (!blob || blob.type !== file.type) throw new Error("사진을 인코딩할 수 없어요.");
      const extension = profilePhotoExtensions[file.type as keyof typeof profilePhotoExtensions];
      const cleaned = new File([blob], `profile-photo.${extension}`, { type: blob.type });
      validateProfilePhoto(cleaned);
      return cleaned;
    } finally {
      bitmap.close();
    }
  } catch {
    throw new Error("사진에서 위치 정보를 제거하지 못했어요. 다른 사진을 선택하거나 다시 시도해 주세요.");
  }
}

type Selection = { file: File; preview: string };

export function usePetProfilePhoto() {
  const [selection, setSelection] = useState<Selection | null>(null);
  const [selectionError, setSelectionError] = useState("");
  const preview = selection?.preview;

  useEffect(() => {
    return () => { if (preview) URL.revokeObjectURL(preview); };
  }, [preview]);

  function select(file: File | null) {
    setSelectionError("");
    if (!file) {
      setSelection(null);
      return;
    }
    try {
      validateProfilePhoto(file);
      setSelection({ file, preview: URL.createObjectURL(file) });
    } catch (cause) {
      setSelection(null);
      setSelectionError(cause instanceof Error ? cause.message : "사진을 선택하지 못했어요.");
    }
  }

  return { selection, selectionError, select };
}

export function savePetProfilePhoto(petId: string, file: File, isCurrent: () => boolean) {
  return uploadPetProfilePhoto(api, petId, file, photoWithoutLocation, isCurrent);
}

export function removePetProfilePhoto(petId: string) {
  return api.remove(petId);
}
