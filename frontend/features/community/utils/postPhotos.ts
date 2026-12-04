import { FILE_BYTES } from "../../media/utils/photoInput.ts";
import type { PostAttachment } from "../types/post.ts";

export const MAX_PHOTOS = 5;
export const PHOTO_LIMIT_NOTICE = "사진은 5장까지 첨부할 수 있어요";
export const PHOTO_UPLOADING_NOTICE = "사진을 올리는 중이에요";
const PHOTO_MIME_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);

type PhotoFile = Readonly<{ name: string; type: string; size: number }>;
type SelectedPhoto<FileType extends PhotoFile> = Readonly<{ localId: string; file: FileType }>;

export type ExistingPostPhoto = Readonly<PostAttachment & { kind: "existing" }>;

type UploadState =
  | { status: "prepared"; assetId: null; submitted: false }
  | { status: "uploading"; assetId: string | null; submitted: false }
  | { status: "ready"; assetId: string; submitted: boolean }
  | { status: "failed"; assetId: string | null; submitted: false; message: string };

export type NewPostPhoto<FileType extends PhotoFile = PhotoFile> =
  SelectedPhoto<FileType> & Readonly<{ kind: "new" } & UploadState>;

export type PostPhoto<FileType extends PhotoFile = PhotoFile> = ExistingPostPhoto | NewPostPhoto<FileType>;
export type PostPhotoKey = Pick<ExistingPostPhoto, "kind" | "assetId"> | Pick<NewPostPhoto, "kind" | "localId">;

// 사진 준비를 기다리는 동안 목록이 바뀔 수 있어 새로 추가할 항목만 돌려준다.
export async function selectPostPhotos<FileType extends PhotoFile>(
  photos: readonly PostPhoto[],
  selected: readonly SelectedPhoto<FileType>[],
  preparePhoto: (file: FileType) => FileType | Promise<FileType>,
) {
  const remaining = Math.max(0, MAX_PHOTOS - photos.length);
  const notices = new Set<string>();
  const added: Extract<NewPostPhoto<FileType>, { status: "prepared" }>[] = [];
  if (selected.length > remaining) notices.add(PHOTO_LIMIT_NOTICE);

  for (const { localId, file } of selected.slice(0, remaining)) {
    if (file.size <= 0 || file.size > FILE_BYTES) {
      notices.add("파일당 최대 15MB까지 추가할 수 있어요.");
      continue;
    }
    if (!PHOTO_MIME_TYPES.has(file.type)) {
      notices.add("JPEG·PNG·WebP 사진만 첨부할 수 있어요.");
      continue;
    }
    try {
      const prepared = await preparePhoto(file);
      added.push({ kind: "new", localId, file: prepared, status: "prepared", assetId: null, submitted: false });
    } catch {
      notices.add("처리한 사진이 15MB를 넘거나 형식을 확인할 수 없어요");
    }
  }
  return { added, notices: [...notices] };
}

type SaveState =
  | { canSave: true; attachmentIds: string[] }
  | { canSave: false; message: string };

export function getPostPhotoSaveState(photos: readonly PostPhoto[]): SaveState {
  if (photos.some((photo) => photo.kind === "new" && photo.status === "failed")) {
    return { canSave: false, message: "올리지 못한 사진을 빼거나 다시 올려 주세요" };
  }

  const attachmentIds: string[] = [];
  for (const photo of photos) {
    if (photo.kind === "new" && photo.status !== "ready") {
      return { canSave: false, message: PHOTO_UPLOADING_NOTICE };
    }
    attachmentIds.push(photo.assetId);
  }
  return { canSave: true, attachmentIds };
}

export function getPostPhotoCancellationIds(photos: readonly PostPhoto[]): string[] {
  return photos.flatMap((photo) =>
    photo.kind === "new" && !photo.submitted && photo.assetId !== null ? [photo.assetId] : [],
  );
}

export function matchesPhoto(photo: PostPhoto, key: PostPhotoKey): boolean {
  return photo.kind === "existing"
    ? key.kind === "existing" && photo.assetId === key.assetId
    : key.kind === "new" && photo.localId === key.localId;
}

export function removePostPhoto<FileType extends PhotoFile>(
  photos: readonly PostPhoto<FileType>[],
  key: PostPhotoKey,
): readonly PostPhoto<FileType>[] {
  return photos.filter((photo) => !matchesPhoto(photo, key));
}

export function movePostPhoto<FileType extends PhotoFile>(
  photos: readonly PostPhoto<FileType>[],
  key: PostPhotoKey,
  direction: "forward" | "backward",
): readonly PostPhoto<FileType>[] {
  const from = photos.findIndex((photo) => matchesPhoto(photo, key));
  const to = from + (direction === "forward" ? -1 : 1);
  if (from < 0 || to < 0 || to >= photos.length) return photos;

  const reordered = [...photos];
  [reordered[from], reordered[to]] = [reordered[to], reordered[from]];
  return reordered;
}
