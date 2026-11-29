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

const waitForProcessing = () => new Promise<void>((resolve) => setTimeout(resolve, 1000));
const processingStatuses = new Set(["PENDING", "UPLOADING", "PROCESSING"]);

export async function uploadPetProfilePhoto(
  api: PhotoUpload,
  petId: string,
  original: File,
  prepare: (file: File) => Promise<File>,
  isCurrent: () => boolean,
  wait = waitForProcessing,
): Promise<boolean> {
  if (!isCurrent()) return false;
  const file = await prepare(original);
  if (!isCurrent()) return false;

  const { assetId } = await api.create(petId, file);
  if (!Number.isSafeInteger(assetId) || assetId <= 0) {
    throw new Error("사진 업로드 정보를 확인하지 못했어요. 다시 시도해 주세요.");
  }
  if (!isCurrent()) return false;
  await api.upload(petId, assetId, file);

  for (let attempt = 0; attempt < 60 && isCurrent(); attempt++) {
    const { status } = await api.status(petId, assetId);
    if (!isCurrent()) return false;
    if (status === "READY") {
      await api.connect(petId, assetId);
      return isCurrent();
    }
    if (!processingStatuses.has(status)) {
      throw new Error("사진 검증에 실패했어요. 다른 사진을 선택하거나 다시 시도해 주세요.");
    }
    await wait();
  }
  if (!isCurrent()) return false;
  throw new Error("사진 처리 시간이 길어지고 있어요. 잠시 후 다시 시도해 주세요.");
}
