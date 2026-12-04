import { useEffect, useLayoutEffect, useRef, useState } from "react";

import { createPetProfilePhotoApi } from "../api/petProfilePhotoApi";
import {
  maxProfilePhotoPixels,
  preparePetProfilePhoto,
  profilePhotoExtensions,
  uploadPetProfilePhoto,
  validateProfilePhoto,
  type PhotoUploadSession,
} from "../utils/petProfilePhoto";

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
  const uploadSession = useRef<PhotoUploadSession | null>(null);
  const activeRequest = useRef<AbortController | null>(null);

  useLayoutEffect(() => () => { activeRequest.current?.abort(); }, []);

  useEffect(() => {
    return () => { if (preview) URL.revokeObjectURL(preview); };
  }, [preview]);

  function select(file: File | null) {
    uploadSession.current = null;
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

  async function run<T>(operation: (api: ReturnType<typeof createPetProfilePhotoApi>, signal: AbortSignal) => Promise<T>) {
    const controller = new AbortController();
    activeRequest.current = controller;
    try {
      const result = await operation(createPetProfilePhotoApi(fetch, controller.signal), controller.signal);
      return controller.signal.aborted ? undefined : result;
    } catch (cause) {
      if (controller.signal.aborted) return undefined;
      throw cause;
    } finally {
      activeRequest.current = null;
    }
  }

  function getSession<PetId extends string | null>(petId: PetId, file: File): PhotoUploadSession<PetId> {
    const current = uploadSession.current;
    if (current?.petId === petId && current.original === file) {
      return current as PhotoUploadSession<PetId>;
    }
    const next = { petId, original: file };
    uploadSession.current = next;
    return next;
  }

  function save(petId: string, file: File) {
    const session = getSession(petId, file);
    return run(async (api, signal) => {
      await uploadPetProfilePhoto(api, session, photoWithoutLocation, signal);
      return true;
    });
  }

  function prepareRegistration(file: File) {
    const session = getSession(null, file);
    return run((api, signal) => preparePetProfilePhoto(api, session, photoWithoutLocation, signal));
  }

  function cancel() {
    activeRequest.current?.abort();
  }

  return { selection, selectionError, select, save, prepareRegistration, cancel };
}
