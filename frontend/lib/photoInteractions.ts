export const PHOTO_UPLOADING_NOTICE = "사진을 올리는 중이에요";
export const PHOTO_UPLOAD_READY_NOTICE = "첨부 준비 완료";

export function photoDragStarted(x: number, y = 0): boolean {
  return Math.hypot(x, y) >= 8;
}

export function nearestPhotoIndex(offsets: readonly number[], position: number): number {
  let nearest = 0;
  for (let index = 1; index < offsets.length; index++) {
    if (Math.abs(offsets[index] - position) < Math.abs(offsets[nearest] - position)) nearest = index;
  }
  return nearest;
}

export function photoPositionText(index: number, count: number): string {
  return `${count}장 중 ${index + 1}번째 사진`;
}

export function photoMovedText(name: string, index: number): string {
  return `${name}, ${index + 1}번째로 이동했어요.`;
}

export function isPhotoBackdropClick({
  startedOnBackdrop, endedOnBackdrop, clickedDialog,
}: {
  startedOnBackdrop: boolean;
  endedOnBackdrop: boolean;
  clickedDialog: boolean;
}): boolean {
  return startedOnBackdrop && endedOnBackdrop && clickedDialog;
}

export function shouldShowFullPhotoUndoNotice({
  showUndo, full, canUndoRemove,
}: { showUndo: boolean; full: boolean; canUndoRemove: boolean }): boolean {
  return showUndo && full && !canUndoRemove;
}

export function createPhotoList<Photo>(photos: readonly Photo[]) {
  return { photos, deletedPhoto: null };
}

export function hasPhotoDeletion({ deletedPhoto }: { deletedPhoto: object | null }): boolean {
  return deletedPhoto !== null;
}

export function nextPhotoDeletionSequence({
  sequence, removedKey, photoKeys, hasDeletedPhoto,
}: {
  sequence: number;
  removedKey: string;
  photoKeys: readonly string[];
  hasDeletedPhoto: boolean;
}): number {
  return hasDeletedPhoto && !photoKeys.includes(removedKey) ? sequence + 1 : sequence;
}

export function photoFocusIndexAfterRemove(index: number, remainingCount: number): number | null {
  return remainingCount === 0 ? null : Math.min(index, remainingCount - 1);
}

export function photoUploadAnnouncement(statuses: readonly ("prepared" | "uploading" | "ready" | "failed")[]): string {
  if (statuses.length === 0 || statuses.includes("failed")) return "";
  return statuses.every((status) => status === "ready") ? PHOTO_UPLOAD_READY_NOTICE : PHOTO_UPLOADING_NOTICE;
}
