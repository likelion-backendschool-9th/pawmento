"use client";

import { useId, useLayoutEffect, useRef, useState, type PointerEvent } from "react";
import { Icon } from "@/components/Icon";
import { AttachmentPhoto } from "@/components/PhotoAttachmentCarousel";
import {
  nextPhotoDeletionSequence, photoDragStarted, photoFocusIndexAfterRemove, photoMovedText, photoUploadAnnouncement,
  PHOTO_UPLOAD_READY_NOTICE, PHOTO_UPLOADING_NOTICE, shouldShowFullPhotoUndoNotice,
} from "@/lib/photoInteractions";
import type { usePostPhotos } from "../hooks/usePostPhotos";
import { MAX_PHOTOS, type PostPhoto } from "../utils/postPhotos";
import s from "./PostEditor.module.css";

type Gesture = { pointerId: number; index: number; x: number; y: number; dragging: boolean };
type FocusAfterEdit =
  | { kind: "remove"; key: string; index: number; previousCount: number }
  | { kind: "move"; key: string; destination: number }
  | { kind: "undo"; previousKeys: ReadonlySet<string> };

function photoKey(photo: PostPhoto<File>) {
  return photo.kind === "existing" ? `existing-${photo.assetId}` : `new-${photo.localId}`;
}

function photoName(photo: PostPhoto<File>, index: number) {
  return photo.kind === "new" ? photo.file.name : `${index + 1}번째 사진`;
}

export function ServerPostPhotos({ uploads, busy }: { uploads: ReturnType<typeof usePostPhotos>; busy: boolean }) {
  const { photos, previewUrls, representative, hasDeletedPhoto, canUndoRemove, saveState } = uploads;
  const addButton = useRef<HTMLButtonElement>(null);
  const picker = useRef<HTMLInputElement>(null);
  const strip = useRef<HTMLOListElement>(null);
  const replacing = useRef<PostPhoto<File> | null>(null);
  const gesture = useRef<Gesture | null>(null);
  const suppressClick = useRef(false);
  const focusAfterEdit = useRef<FocusAfterEdit | null>(null);
  const [focusRevision, setFocusRevision] = useState(0);
  const [drag, setDrag] = useState<{ index: number; target: number; x: number; y: number }>();
  const [positionMessage, setPositionMessage] = useState("");
  const [deletionAnnouncement, setDeletionAnnouncement] = useState<{ sequence: number; pendingKey: string | null }>({
    sequence: 0, pendingKey: null,
  });
  const fullUndoNoticeId = useId();
  const full = photos.length >= MAX_PHOTOS;
  const sortable = !busy && photos.length > 1;
  const showUndo = hasDeletedPhoto;
  const showFullUndoNotice = shouldShowFullPhotoUndoNotice({ showUndo, full, canUndoRemove });
  const uploadAnnouncement = photoUploadAnnouncement(photos.flatMap((photo) => photo.kind === "new" ? [photo.status] : []));

  if (deletionAnnouncement.pendingKey !== null) {
    const sequence = nextPhotoDeletionSequence({
      sequence: deletionAnnouncement.sequence,
      removedKey: deletionAnnouncement.pendingKey,
      photoKeys: photos.map(photoKey),
      hasDeletedPhoto,
    });
    setDeletionAnnouncement({ sequence, pendingKey: null });
  }

  useLayoutEffect(() => {
    const focus = focusAfterEdit.current;
    if (!focus) return;
    focusAfterEdit.current = null;
    let index: number;
    switch (focus.kind) {
      case "remove": {
        if (!canUndoRemove || photos.length !== focus.previousCount - 1 ||
          photos.some((photo) => photoKey(photo) === focus.key)) return;
        const nextIndex = photoFocusIndexAfterRemove(focus.index, photos.length);
        if (nextIndex === null) {
          addButton.current?.focus();
          return;
        }
        index = nextIndex;
        break;
      }
      case "move":
        index = photos.findIndex((photo) => photoKey(photo) === focus.key);
        if (index !== focus.destination) return;
        break;
      case "undo": {
        if (canUndoRemove || photos.length !== focus.previousKeys.size + 1) return;
        const added = photos.filter((photo) => !focus.previousKeys.has(photoKey(photo)));
        if (added.length !== 1) return;
        index = photos.indexOf(added[0]);
        break;
      }
    }
    strip.current?.children[index]?.querySelector<HTMLButtonElement>("[data-photo-preview]")?.focus();
  }, [photos, canUndoRemove, focusRevision]);

  useLayoutEffect(() => () => {
    setPositionMessage("");
    setDrag(undefined);
    focusAfterEdit.current = null;
    gesture.current = null;
  }, []);

  function scheduleFocus(focus: FocusAfterEdit) {
    focusAfterEdit.current = focus;
    // 훅이 요청을 무시해 목록이 그대로여도 이 예약을 확인한다.
    setFocusRevision((revision) => revision + 1);
  }

  function choosePhoto(photo: PostPhoto<File> | null) {
    const input = picker.current;
    if (!input || busy || (!photo && full)) return;
    replacing.current = photo;
    input.multiple = photo === null;
    input.click();
  }

  function dropIndex(x: number, y: number): number {
    const list = strip.current;
    if (!list) return -1;
    const bounds = list.getBoundingClientRect();
    if (x < bounds.left - 16 || x > bounds.right + 16 || y < bounds.top - 16 || y > bounds.bottom + 16) return -1;
    let nearest = -1;
    let distance = Infinity;
    for (const [index, item] of Array.from(list.children).entries()) {
      const rect = item.getBoundingClientRect();
      const edge = item.querySelector("[data-photo-preview]")?.clientWidth ?? rect.width;
      const offset = Math.hypot(x - rect.left - rect.width / 2, y - rect.top - edge / 2);
      if (offset < distance) {
        nearest = index;
        distance = offset;
      }
    }
    return nearest;
  }

  function dragStart(event: PointerEvent<HTMLButtonElement>, index: number) {
    if (!event.isPrimary || event.button !== 0) return;
    suppressClick.current = false;
    if (!sortable) return;
    gesture.current = { pointerId: event.pointerId, index, x: event.clientX, y: event.clientY, dragging: false };
    event.currentTarget.setPointerCapture(event.pointerId);
  }

  function dragMove(event: PointerEvent<HTMLButtonElement>) {
    const active = gesture.current;
    if (!active || active.pointerId !== event.pointerId) return;
    const x = event.clientX - active.x;
    const y = event.clientY - active.y;
    if (!active.dragging && !photoDragStarted(x, y)) return;
    active.dragging = true;
    setDrag({ index: active.index, x, y, target: dropIndex(event.clientX, event.clientY) });
  }

  function dragEnd(event: PointerEvent<HTMLButtonElement>) {
    const active = gesture.current;
    if (!active || active.pointerId !== event.pointerId) return;
    gesture.current = null;
    setDrag(undefined);
    if (!active.dragging) return;
    suppressClick.current = true;
    if (event.type !== "pointerup" || !sortable) return;
    const target = dropIndex(event.clientX, event.clientY);
    const photo = photos[active.index];
    if (!photo || target < 0 || target === active.index) return;
    uploads.moveToIndex(photo, target);
    setPositionMessage(photoMovedText(photoName(photo, active.index), target));
  }

  return (
    <>
      <input ref={picker} type="file" hidden aria-label="사진 파일 선택" accept="image/jpeg,image/png,image/webp"
        disabled={busy}
        onChange={({ currentTarget }) => {
          const files = Array.from(currentTarget.files ?? []);
          currentTarget.value = "";
          const target = replacing.current;
          replacing.current = null;
          if (busy || files.length === 0) return;
          if (target) {
            void uploads.replace(target, files[0]);
          } else if (!full) {
            void uploads.add(files);
          }
        }}
      />
      {(photos.length > 0 || showUndo || uploads.notices.length > 0 || !saveState.canSave) && (
        <div className={s.photos}>
          {photos.length > 0 && (
            <>
              <div className={s.photoHeader}>
                <h2>첨부 사진</h2>
                {photos.length > 1 && <p>드래그로 순서 변경</p>}
              </div>
              <ol ref={strip} className={s.photoStrip} aria-label="첨부 사진" data-sortable={sortable}>
                {photos.map((photo, index) => {
                  const name = photoName(photo, index);
                  const existing = photo.kind === "existing";
                  const src = existing ? photo.thumbnailUrl || photo.contentUrl : previewUrls.get(photo.localId);
                  const isRepresentative = photo === representative;
                  const dragging = drag?.index === index;
                  return (
                    <li key={photoKey(photo)} data-drop-target={drag?.target === index && !dragging}>
                      <button type="button" data-photo-preview data-dragging={dragging} className={s.photoPreview}
                        style={dragging ? { transform: `translate(${drag.x}px, ${drag.y}px)` } : undefined}
                        aria-label={`${isRepresentative ? "대표 사진 " : ""}${name} 교체`}
                        aria-keyshortcuts={sortable ? "ArrowLeft ArrowRight" : undefined}
                        disabled={busy}
                        onPointerDown={(event) => dragStart(event, index)} onPointerMove={dragMove}
                        onPointerUp={dragEnd} onPointerCancel={dragEnd} onLostPointerCapture={dragEnd}
                        onContextMenu={(event) => { if (sortable) event.preventDefault(); }}
                        onClick={(event) => {
                          if (event.detail === 0 || !suppressClick.current) choosePhoto(photo);
                          suppressClick.current = false;
                        }}
                        onKeyDown={(event) => {
                          if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
                          event.preventDefault();
                          const previous = event.key === "ArrowLeft";
                          const destination = index + (previous ? -1 : 1);
                          if (!sortable || destination < 0 || destination >= photos.length) return;
                          scheduleFocus({ kind: "move", key: photoKey(photo), destination });
                          uploads.move(photo, previous ? "forward" : "backward");
                          setPositionMessage(photoMovedText(name, destination));
                        }}>
                        {src && <AttachmentPhoto src={src} alt="" className={s.photoThumbnail} draggable={false} />}
                        {isRepresentative && <span className={s.photoRepresentative}>대표</span>}
                      </button>
                      <button className={s.photoRemove} type="button" aria-label={`${name} 삭제`} disabled={busy}
                        onClick={() => {
                          const key = photoKey(photo);
                          scheduleFocus({ kind: "remove", key, index, previousCount: photos.length });
                          setDeletionAnnouncement((previous) => ({ sequence: previous.sequence, pendingKey: key }));
                          setPositionMessage("");
                          uploads.remove(photo);
                        }}><Icon name="close" size={14} /></button>
                      {!existing && (
                        <div className={s.photoStatus}>
                          <span role={photo.status === "failed" ? "status" : undefined} data-failed={photo.status === "failed"}>{
                            photo.status === "failed" ? photo.message
                              : photo.status === "ready" ? PHOTO_UPLOAD_READY_NOTICE : PHOTO_UPLOADING_NOTICE
                          }</span>
                          {photo.status === "failed" && (
                            <button type="button" disabled={busy} onClick={() => void uploads.retry(photo)}>다시 올리기</button>
                          )}
                        </div>
                      )}
                    </li>
                  );
                })}
              </ol>
            </>
          )}
          {showUndo && (
            <div className={s.photoUndo}>
              <span>사진을 삭제했어요.</span>
              <div className={s.photoUndoActions}>
                <button type="button" disabled={busy || !canUndoRemove}
                  aria-describedby={showFullUndoNotice ? fullUndoNoticeId : undefined}
                  onClick={() => {
                    scheduleFocus({ kind: "undo", previousKeys: new Set(photos.map(photoKey)) });
                    uploads.undoRemove();
                  }}>되돌리기</button>
                {showFullUndoNotice && (
                  <span id={fullUndoNoticeId} className={s.photoUndoNotice} role="status">
                    사진이 가득 차서 되돌릴 수 없어요.
                  </span>
                )}
              </div>
            </div>
          )}
          {uploads.notices.map((notice) => <p key={notice} className={s.notice} role="status">{notice}</p>)}
          {!saveState.canSave && (
            <p className={s.notice} role={saveState.message === PHOTO_UPLOADING_NOTICE ? undefined : "status"}>
              {saveState.message}
            </p>
          )}
        </div>
      )}
      <span className="visually-hidden" role="status">{positionMessage}</span>
      <span className="visually-hidden" role="status">{uploadAnnouncement}</span>
      <span className="visually-hidden" role="status">
        {showUndo && <span key={deletionAnnouncement.sequence}>사진을 삭제했어요.</span>}
      </span>
      <div className={s.attachmentBar}>
        <button type="button" ref={addButton} className={s.addPhoto} aria-label="사진 추가" disabled={busy || full}
          onClick={() => choosePhoto(null)}><span><Icon name="camera" size={18} /></span></button>
        <span className={s.photoCount}><span className="visually-hidden">첨부 사진 수 </span>{photos.length}/{MAX_PHOTOS}</span>
      </div>
    </>
  );
}
