"use client";

import { useCallback, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { createId } from "../../../lib/id.ts";
import { createPhotoList, hasPhotoDeletion } from "../../../lib/photoInteractions.ts";
import { preparePhoto } from "../../media/hooks/preparePhoto.ts";
import type { PostAttachment } from "../types/post.ts";
import {
  MAX_PHOTOS, PHOTO_LIMIT_NOTICE, PHOTO_UPLOADING_NOTICE, getPostPhotoDraftCancellationIds, getPostPhotoSaveState,
  cancelPostPhotoAssets, canUndoPostPhotoDeletion, clearDeletedPostPhoto, editPostPhoto, getRepresentativePostPhoto,
  getPostPhotoReplacementTarget, matchesPhoto, movePostPhoto, movePostPhotoToIndex, selectPostPhotos,
  undoPostPhotoDeletion, uploadPostPhoto,
  type NewPostPhoto, type PostPhoto, type PostPhotoKey, type PostPhotoList,
} from "../utils/postPhotos.ts";

type Draft = PostPhotoList<File> & {
  previewUrls: ReadonlyMap<string, string>;
  notices: readonly string[];
  pendingSelections: number;
};

const emptyDraft: Draft = { ...createPhotoList([]), previewUrls: new Map(), notices: [], pendingSelections: 0 };

type Editor = {
  draft: Draft;
  selectionVersion: number;
  preparing: Promise<void>;
  upload: { localId: string; controller: AbortController } | null;
};

function saveStateOf(draft: Draft): ReturnType<typeof getPostPhotoSaveState> {
  const state = getPostPhotoSaveState(draft.photos);
  return state.canSave && draft.pendingSelections > 0
    ? { canSave: false, message: PHOTO_UPLOADING_NOTICE }
    : state;
}

function releasePreview(previewUrls: Map<string, string>, photo: PostPhoto<File> | undefined) {
  if (photo?.kind !== "new") return;
  const url = previewUrls.get(photo.localId);
  if (url) URL.revokeObjectURL(url);
  previewUrls.delete(photo.localId);
}

function stopUpload(editor: Editor) {
  editor.upload?.controller.abort();
  editor.upload = null;
}

export function usePostPhotos() {
  const { account, dependencies: { postMediaUpload: api }, isHttpSessionCurrent, sessionGeneration } = useApp();
  const accountId = account?.id;
  const current = useRef<Editor | null>(null);
  const [view, setView] = useState({ generation: sessionGeneration, draft: emptyDraft });
  const draft = view.generation === sessionGeneration ? view.draft : emptyDraft;

  const sessionCurrent = useCallback(
    () => accountId !== undefined && isHttpSessionCurrent(accountId, sessionGeneration),
    [accountId, isHttpSessionCurrent, sessionGeneration],
  );
  const publish = useCallback((editor: Editor, next: Draft) => {
    editor.draft = next;
    setView({ generation: sessionGeneration, draft: next });
  }, [sessionGeneration]);
  const cancel = useCallback(async (assetId: string) => {
    if (sessionCurrent()) await api.cancel(null, assetId).catch(() => undefined);
  }, [api, sessionCurrent]);
  const disposeDraft = useCallback((old: Draft) => {
    cancelPostPhotoAssets(getPostPhotoDraftCancellationIds(old), cancel);
    for (const url of old.previewUrls.values()) URL.revokeObjectURL(url);
  }, [cancel]);

  useLayoutEffect(() => {
    const editor: Editor = { draft: emptyDraft, selectionVersion: 0, preparing: Promise.resolve(), upload: null };
    current.current = editor;
    return () => {
      current.current = null;
      stopUpload(editor);
      disposeDraft(editor.draft);
    };
  }, [disposeDraft]);

  const initialize = useCallback((attachments: PostAttachment[]) => {
    const editor = current.current;
    if (!editor || !sessionCurrent()) return;
    editor.selectionVersion++;
    stopUpload(editor);
    disposeDraft(editor.draft);
    const photos = attachments.map((photo) => ({ ...photo, kind: "existing" } satisfies PostPhoto<File>));
    publish(editor, { ...emptyDraft, ...createPhotoList(photos) });
  }, [disposeDraft, publish, sessionCurrent]);

  function isActive(editor: Editor) {
    return current.current === editor && sessionCurrent();
  }

  function replacePhoto(editor: Editor, next: NewPostPhoto<File>) {
    publish(editor, { ...editor.draft, photos: editor.draft.photos.map((photo) => matchesPhoto(photo, next) ? next : photo) });
  }

  async function uploadPrepared(editor: Editor) {
    while (!editor.upload && isActive(editor)) {
      const photo = editor.draft.photos.find((item) => item.kind === "new" && item.status === "prepared");
      if (!photo) return;
      const upload = { localId: photo.localId, controller: new AbortController() };
      editor.upload = upload;
      try {
        await uploadPostPhoto({
          api, photo, controller: upload.controller, cancel,
          stillListed: () => isActive(editor) && editor.upload === upload &&
            editor.draft.photos.some((item) => matchesPhoto(item, photo)),
          update: (next) => replacePhoto(editor, next),
        });
      } finally {
        if (editor.upload === upload) editor.upload = null;
      }
    }
  }

  async function select(files: File[], replaceKey?: PostPhotoKey) {
    const editor = current.current;
    if (!editor || !isActive(editor) || files.length === 0) return;
    const version = editor.selectionVersion;
    const selected = files.map((file) => ({ localId: createId(), file }));
    const isCurrentSelection = () => isActive(editor) && editor.selectionVersion === version;
    publish(editor, { ...editor.draft, pendingSelections: editor.draft.pendingSelections + 1 });
    const addition = editor.preparing.then(async () => {
      if (!isCurrentSelection()) return;
      const photos = editor.draft.photos;
      const target = replaceKey && resolveReplacementTarget(editor, replaceKey);
      if (replaceKey && !target) return;
      const result = await selectPostPhotos(target ? photos.filter((photo) => photo !== target) : photos, selected, preparePhoto);
      if (!isCurrentSelection()) return;

      if (replaceKey) {
        const currentTarget = resolveReplacementTarget(editor, replaceKey);
        if (!currentTarget) return;
        const replacement = result.added[0];
        if (replacement) applyEdit(editor, currentTarget, replacement);
        else publish(editor, { ...editor.draft, notices: result.notices });
        return;
      }
      const remaining = Math.max(0, MAX_PHOTOS - editor.draft.photos.length);
      const added = result.added.slice(0, remaining);
      const notices = new Set(result.notices);
      if (added.length < result.added.length) notices.add(PHOTO_LIMIT_NOTICE);
      const previewUrls = new Map(editor.draft.previewUrls);
      for (const photo of added) previewUrls.set(photo.localId, URL.createObjectURL(photo.file));
      publish(editor, { ...editor.draft, photos: [...editor.draft.photos, ...added], previewUrls, notices: [...notices] });
      void uploadPrepared(editor);
    }).finally(() => {
      if (isCurrentSelection()) publish(editor, { ...editor.draft, pendingSelections: editor.draft.pendingSelections - 1 });
    });
    editor.preparing = addition.catch(() => undefined);
    await addition;
  }

  function resolveReplacementTarget(editor: Editor, key: PostPhotoKey) {
    const { draft } = editor;
    const { target, notices } = getPostPhotoReplacementTarget(draft.photos, key);
    if (!target) publish(editor, { ...draft, notices });
    return target;
  }

  async function retry(photo: NewPostPhoto<File>) {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    const failed = editor.draft.photos.find((item) => matchesPhoto(item, photo));
    if (failed?.kind !== "new" || failed.status !== "failed") return;
    const { localId, file } = failed;
    if (failed.assetId !== null) {
      const retrying = { ...failed, assetId: null };
      replacePhoto(editor, retrying);
      await cancel(failed.assetId);
      if (!isActive(editor) || !editor.draft.photos.includes(retrying)) return;
    }
    replacePhoto(editor, { kind: "new", localId, file, status: "prepared", assetId: null, submitted: false });
    void uploadPrepared(editor);
  }

  function applyEdit(editor: Editor, key: PostPhotoKey, replacement?: NewPostPhoto<File>) {
    const { draft } = editor;
    const edit = editPostPhoto(draft, key, replacement);
    if (!edit) return;
    const { photos, deletedPhoto, removed, cancellationIds } = edit;
    const previewUrls = new Map(draft.previewUrls);
    releasePreview(previewUrls, draft.deletedPhoto?.photo);
    if (replacement) {
      releasePreview(previewUrls, removed);
      previewUrls.set(replacement.localId, URL.createObjectURL(replacement.file));
    }
    if (removed.kind === "new" && editor.upload?.localId === removed.localId) stopUpload(editor);
    publish(editor, { ...draft, photos, deletedPhoto, previewUrls, notices: [] });
    cancelPostPhotoAssets(cancellationIds, cancel);
    void uploadPrepared(editor);
  }

  function remove(key: PostPhotoKey) {
    const editor = current.current;
    if (editor && isActive(editor)) applyEdit(editor, key);
  }

  function undoRemove() {
    const editor = current.current;
    if (!editor || !isActive(editor) || !editor.draft.deletedPhoto) return;
    const { draft } = editor;
    const removed = editor.draft.deletedPhoto.photo;
    const result = undoPostPhotoDeletion(draft, createId);
    if (!result) return;
    const { photos, deletedPhoto, restored } = result;
    const previewUrls = new Map(draft.previewUrls);
    if (removed.kind === "new" && restored.kind === "new" && removed.localId !== restored.localId) {
      const url = previewUrls.get(removed.localId);
      if (url) previewUrls.set(restored.localId, url);
      previewUrls.delete(removed.localId);
    }
    publish(editor, { ...draft, photos, deletedPhoto, previewUrls, notices: [] });
    void uploadPrepared(editor);
  }

  function move(key: PostPhotoKey, direction: "forward" | "backward") {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    publish(editor, { ...editor.draft, photos: movePostPhoto(editor.draft.photos, key, direction) });
  }

  function moveToIndex(key: PostPhotoKey, index: number) {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    publish(editor, { ...editor.draft, photos: movePostPhotoToIndex(editor.draft.photos, key, index) });
  }

  function completeSave() {
    const editor = current.current;
    if (!editor || !isActive(editor) || !editor.draft.deletedPhoto) return;
    const { draft } = editor;
    const { deletedPhoto, cancellationIds } = clearDeletedPostPhoto(draft);
    const previewUrls = new Map(draft.previewUrls);
    releasePreview(previewUrls, draft.deletedPhoto?.photo);
    publish(editor, { ...draft, deletedPhoto, previewUrls });
    cancelPostPhotoAssets(cancellationIds, cancel);
  }

  function setSubmitted(submitted: boolean) {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    if (submitted && !saveStateOf(editor.draft).canSave) return;
    const photos = editor.draft.photos.map((photo) => photo.kind === "new" && photo.status === "ready"
      ? { ...photo, submitted }
      : photo);
    publish(editor, { ...editor.draft, photos });
  }

  return {
    photos: draft.photos,
    previewUrls: draft.previewUrls,
    notices: draft.notices,
    representative: getRepresentativePostPhoto(draft.photos),
    hasDeletedPhoto: hasPhotoDeletion(draft),
    canUndoRemove: canUndoPostPhotoDeletion(draft),
    saveState: saveStateOf(draft),
    initialize, retry, remove, undoRemove, move, moveToIndex, completeSave,
    add: (files: File[]) => select(files),
    replace: (key: PostPhotoKey, file: File) => select([file], key),
    markSubmitted: () => setSubmitted(true),
    releaseSubmitted: () => setSubmitted(false),
  };
}
