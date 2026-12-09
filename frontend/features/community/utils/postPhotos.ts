import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { PHOTO_UPLOADING_NOTICE } from "../../../lib/photoInteractions.ts";
import { mediaFailure, type createMediaUploadApi } from "../../media/api/mediaUploadApi.ts";
import { FILE_BYTES } from "../../media/utils/photoInput.ts";
import type { PostAttachment } from "../types/post.ts";

export const MAX_PHOTOS = 5;
export const PHOTO_LIMIT_NOTICE = "사진은 5장까지 첨부할 수 있어요";
export { PHOTO_UPLOADING_NOTICE };
export const PHOTO_REPLACEMENT_TARGET_MISSING_NOTICE = "교체할 사진이 이미 삭제돼 교체하지 못했어요.";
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

type DeletedPostPhoto<FileType extends PhotoFile> = Readonly<{ photo: PostPhoto<FileType>; index: number }>;
export type PostPhotoList<FileType extends PhotoFile = PhotoFile> = Readonly<{
  photos: readonly PostPhoto<FileType>[];
  deletedPhoto: DeletedPostPhoto<FileType> | null;
}>;

export function getPostPhotoReplacementTarget<FileType extends PhotoFile>(
  photos: readonly PostPhoto<FileType>[],
  key: PostPhotoKey,
): { target: PostPhoto<FileType>; notices: [] } | { target: null; notices: [string] } {
  const target = photos.find((photo) => matchesPhoto(photo, key));
  return target ? { target, notices: [] } : { target: null, notices: [PHOTO_REPLACEMENT_TARGET_MISSING_NOTICE] };
}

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

export function cancelPostPhotoAssets(assetIds: readonly string[], cancel: (assetId: string) => Promise<unknown>) {
  for (const assetId of assetIds) void cancel(assetId);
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
  return movePhotoBetweenIndices(photos, from, to);
}

export function movePostPhotoToIndex<FileType extends PhotoFile>(
  photos: readonly PostPhoto<FileType>[],
  key: PostPhotoKey,
  to: number,
): readonly PostPhoto<FileType>[] {
  const from = photos.findIndex((photo) => matchesPhoto(photo, key));
  return movePhotoBetweenIndices(photos, from, to);
}

function movePhotoBetweenIndices<FileType extends PhotoFile>(
  photos: readonly PostPhoto<FileType>[],
  from: number,
  to: number,
): readonly PostPhoto<FileType>[] {
  const photo = photos[from];
  if (!photo || !Number.isInteger(to) || to < 0 || to >= photos.length || from === to) return photos;
  const reordered = [...photos];
  reordered.splice(from, 1);
  reordered.splice(to, 0, photo);
  return reordered;
}

export function getRepresentativePostPhoto<FileType extends PhotoFile>(photos: readonly PostPhoto<FileType>[]) {
  return photos[0] ?? null;
}

export function clearDeletedPostPhoto(list: PostPhotoList) {
  const photo = list.deletedPhoto?.photo;
  // 전송 중이었던 자산은 삭제 시점 또는 발급 응답을 받았을 때 취소한다.
  const cancellationIds = photo && !(photo.kind === "new" && photo.status === "uploading")
    ? getPostPhotoCancellationIds([photo])
    : [];
  return { deletedPhoto: null, cancellationIds };
}

export function getPostPhotoDraftCancellationIds(list: PostPhotoList): string[] {
  return [...getPostPhotoCancellationIds(list.photos), ...clearDeletedPostPhoto(list).cancellationIds];
}

export function editPostPhoto<FileType extends PhotoFile>(
  list: PostPhotoList<FileType>,
  key: PostPhotoKey,
  replacement?: NewPostPhoto<FileType>,
) {
  const index = list.photos.findIndex((photo) => matchesPhoto(photo, key));
  const removed = list.photos[index];
  if (!removed) return null;
  const photos = replacement ? list.photos.map((photo, position) => position === index ? replacement : photo)
    : removePostPhoto(list.photos, key);
  const { cancellationIds } = clearDeletedPostPhoto(list);
  const uploading = removed.kind === "new" && removed.status === "uploading";
  if (replacement || uploading) cancellationIds.push(...getPostPhotoCancellationIds([removed]));
  return { photos, deletedPhoto: replacement ? null : { photo: removed, index }, removed, cancellationIds };
}

export function canUndoPostPhotoDeletion(list: PostPhotoList): boolean {
  return list.deletedPhoto !== null && list.photos.length < MAX_PHOTOS;
}

export function undoPostPhotoDeletion<FileType extends PhotoFile>(list: PostPhotoList<FileType>, newLocalId: () => string) {
  const deleted = list.deletedPhoto;
  if (!deleted || !canUndoPostPhotoDeletion(list)) return null;
  const { photo, index } = deleted;
  const restored: PostPhoto<FileType> = photo.kind === "new" && photo.status === "uploading"
    ? { ...photo, localId: newLocalId(), status: "prepared", assetId: null }
    : photo;
  const photos = [...list.photos];
  photos.splice(index, 0, restored);
  return { photos, deletedPhoto: null, restored };
}

const POLL_TIMEOUT_MS = 120_000;

function waitForPoll(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    signal.throwIfAborted();
    const abort = () => {
      clearTimeout(timer);
      reject(signal.reason);
    };
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", abort);
      resolve();
    }, ms);
    signal.addEventListener("abort", abort, { once: true });
  });
}

export async function uploadPostPhoto({
  api, photo, controller, stillListed, update, cancel,
}: {
  api: Pick<ReturnType<typeof createMediaUploadApi>, "create" | "upload" | "get">;
  photo: NewPostPhoto<File>;
  controller: AbortController;
  stillListed: () => boolean;
  update: (photo: NewPostPhoto<File>) => void;
  cancel: (assetId: string) => Promise<unknown>;
}) {
  const { signal } = controller;
  let assetId: string | null = null;
  let timeout: ReturnType<typeof setTimeout> | undefined;
  update({ ...photo, status: "uploading", assetId: null, submitted: false });

  try {
    // 사진이 빠져도 발급 응답을 받아야 자산 ID로 업로드 세션을 취소할 수 있다.
    let asset = await api.create(null, photo.file);
    assetId = asset.assetId;
    if (!stillListed()) {
      void cancel(assetId);
      return;
    }
    update({ ...photo, status: "uploading", assetId, submitted: false });
    if (asset.status !== "PENDING") throw Error(`사진 업로드 시작 상태: ${asset.status}`);
    asset = await api.upload(null, assetId, photo.file, signal);

    for (let polls = 0; stillListed() && (asset.status === "UPLOADING" || asset.status === "PROCESSING"); polls++) {
      timeout ??= setTimeout(() => controller.abort(), POLL_TIMEOUT_MS);
      await waitForPoll(polls < 10 ? 2_000 : 5_000, signal);
      if (!stillListed()) break;
      signal.throwIfAborted();
      asset = await api.get(null, assetId, signal, "IMAGE");
    }

    if (!stillListed()) return;
    signal.throwIfAborted();
    if (asset.status !== "READY") throw Error(`사진 업로드 결과 상태: ${asset.status}`);
    update({ ...photo, status: "ready", assetId, submitted: false });
  } catch (cause) {
    if (!stillListed()) return;
    const message = cause instanceof ApplicationError && "status" in cause && cause.status === 403
      ? "사진에 접근할 수 없어요."
      : mediaFailure(cause).message;
    update({ ...photo, status: "failed", assetId, submitted: false, message });
  } finally {
    clearTimeout(timeout);
  }
}
