type PhotoUpload = {
  create: (petId: string, file: File) => Promise<{ assetId: number }>;
  upload: (petId: string, assetId: number, file: File) => Promise<void>;
  status: (petId: string, assetId: number) => Promise<{ status: string }>;
  connect: (petId: string, assetId: number) => Promise<void>;
};

export const profilePhotoExtensions = {
  "image/jpeg": "jpg",
  "image/png": "png",
  "image/webp": "webp",
} as const;

export const maxProfilePhotoBytes = 15 * 1024 * 1024;
export const maxProfilePhotoPixels = 40_000_000;

export function validateProfilePhoto(file: File) {
  if (!Object.hasOwn(profilePhotoExtensions, file.type)) {
    throw new Error("JPG, PNG, WebP 사진을 선택해 주세요.");
  }
  if (file.size === 0 || file.size > maxProfilePhotoBytes) {
    throw new Error("15MiB 이하의 사진을 선택해 주세요.");
  }
}

export type PhotoUploadSession = {
  petId: string;
  original: File;
  pending?: { assetId: number; file: File };
};

function waitForProcessing(signal: AbortSignal) {
  return new Promise<void>((resolve, reject) => {
    signal.throwIfAborted();
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", cancel);
      resolve();
    }, 1000);
    function cancel() {
      clearTimeout(timer);
      reject(signal.reason);
    }
    signal.addEventListener("abort", cancel, { once: true });
  });
}

const processingStatuses = new Set(["PENDING", "UPLOADING", "PROCESSING"]);

export async function uploadPetProfilePhoto(
  api: PhotoUpload,
  session: PhotoUploadSession,
  prepare: (file: File) => Promise<File>,
  signal: AbortSignal,
  wait = waitForProcessing,
): Promise<void> {
  signal.throwIfAborted();
  const { petId, original } = session;
  let pending = session.pending;
  let status: string;
  if (pending) {
    // 응답을 놓친 전송은 서버 상태를 먼저 확인하고, 아직 받지 않은 경우에만 같은 파일을 보낸다.
    ({ status } = await api.status(petId, pending.assetId));
    if (status === "PENDING") {
      signal.throwIfAborted();
      await api.upload(petId, pending.assetId, pending.file);
      ({ status } = await api.status(petId, pending.assetId));
    }
  } else {
    const file = await prepare(original);
    signal.throwIfAborted();
    const { assetId } = await api.create(petId, file);
    if (!Number.isSafeInteger(assetId) || assetId <= 0) {
      throw new Error("사진 업로드 정보를 확인하지 못했어요. 다시 시도해 주세요.");
    }
    pending = session.pending = { assetId, file };
    await api.upload(petId, assetId, file);
    ({ status } = await api.status(petId, assetId));
  }

  for (let attempt = 0; attempt < 60; attempt++) {
    signal.throwIfAborted();
    if (status === "READY") {
      await api.connect(petId, pending.assetId);
      session.pending = undefined;
      return;
    }
    if (!processingStatuses.has(status)) {
      session.pending = undefined;
      throw new Error("사진 검증에 실패했어요. 다른 사진을 선택하거나 다시 시도해 주세요.");
    }
    if (attempt === 59) break;
    await wait(signal);
    ({ status } = await api.status(petId, pending.assetId));
  }
  throw new Error("사진 처리 시간이 길어지고 있어요. 잠시 후 다시 시도해 주세요.");
}
