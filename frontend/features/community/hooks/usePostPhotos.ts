"use client";

import { useCallback, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { createId } from "../../../lib/id.ts";
import { mediaFailure } from "../../media/api/mediaUploadApi.ts";
import { preparePhoto } from "../../media/hooks/preparePhoto.ts";
import type { PostAttachment } from "../types/post.ts";
import {
  MAX_PHOTOS, PHOTO_LIMIT_NOTICE, PHOTO_UPLOADING_NOTICE, getPostPhotoCancellationIds, getPostPhotoSaveState,
  matchesPhoto, movePostPhoto, removePostPhoto, selectPostPhotos,
  type NewPostPhoto, type PostPhoto, type PostPhotoKey,
} from "../utils/postPhotos.ts";

const POLL_TIMEOUT_MS = 120_000;

type Draft = {
  photos: readonly PostPhoto<File>[];
  previewUrls: ReadonlyMap<string, string>;
  notices: readonly string[];
  pendingSelections: number;
};

const emptyDraft: Draft = { photos: [], previewUrls: new Map(), notices: [], pendingSelections: 0 };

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
    for (const assetId of getPostPhotoCancellationIds(old.photos)) void cancel(assetId);
    for (const url of old.previewUrls.values()) URL.revokeObjectURL(url);
  }, [cancel]);

  useLayoutEffect(() => {
    const editor: Editor = { draft: emptyDraft, selectionVersion: 0, preparing: Promise.resolve(), upload: null };
    current.current = editor;
    return () => {
      current.current = null;
      editor.upload?.controller.abort();
      disposeDraft(editor.draft);
    };
  }, [disposeDraft]);

  const initialize = useCallback((attachments: PostAttachment[]) => {
    const editor = current.current;
    if (!editor || !sessionCurrent()) return;
    editor.selectionVersion++;
    editor.upload?.controller.abort();
    disposeDraft(editor.draft);
    publish(editor, { ...emptyDraft, photos: attachments.map((photo) => ({ ...photo, kind: "existing" })) });
  }, [disposeDraft, publish, sessionCurrent]);

  function isActive(editor: Editor) {
    return current.current === editor && sessionCurrent();
  }

  function replacePhoto(editor: Editor, next: NewPostPhoto<File>) {
    publish(editor, { ...editor.draft, photos: editor.draft.photos.map((photo) => matchesPhoto(photo, next) ? next : photo) });
  }

  async function uploadPrepared(editor: Editor) {
    if (editor.upload) return;
    while (isActive(editor)) {
      const photo = editor.draft.photos.find((item) => item.kind === "new" && item.status === "prepared");
      if (!photo) return;
      const controller = new AbortController();
      const { signal } = controller;
      editor.upload = { localId: photo.localId, controller };
      const stillListed = () => isActive(editor) && editor.draft.photos.some((item) => matchesPhoto(item, photo));
      let assetId: string | null = null;
      let timeout: ReturnType<typeof setTimeout> | undefined;
      replacePhoto(editor, { ...photo, status: "uploading" });

      try {
        let asset = await api.create(null, photo.file, signal);
        assetId = asset.assetId;
        if (!stillListed()) {
          void cancel(assetId);
          continue;
        }
        replacePhoto(editor, { ...photo, status: "uploading", assetId });
        if (asset.status !== "PENDING") throw Error(`사진 업로드 시작 상태: ${asset.status}`);
        asset = await api.upload(null, assetId, photo.file, signal);

        for (let polls = 0; stillListed() && (asset.status === "UPLOADING" || asset.status === "PROCESSING"); polls++) {
          timeout ??= setTimeout(() => controller.abort(), POLL_TIMEOUT_MS);
          await waitForPoll(polls < 10 ? 2_000 : 5_000, signal);
          if (!stillListed()) break;
          signal.throwIfAborted();
          asset = await api.get(null, assetId, signal, "IMAGE");
        }

        if (!stillListed()) continue;
        signal.throwIfAborted();
        if (asset.status !== "READY") throw Error(`사진 업로드 결과 상태: ${asset.status}`);
        replacePhoto(editor, { ...photo, status: "ready", assetId });
      } catch (cause) {
        if (!stillListed()) continue;
        const message = cause instanceof ApplicationError && "status" in cause && cause.status === 403
          ? "사진에 접근할 수 없어요. 커뮤니티 글에 사진을 올릴 권한을 확인해 주세요."
          : mediaFailure(cause).message;
        replacePhoto(editor, { ...photo, status: "failed", assetId, message });
      } finally {
        clearTimeout(timeout);
        editor.upload = null;
      }
    }
  }

  async function add(files: File[]) {
    const editor = current.current;
    if (!editor || !isActive(editor) || files.length === 0) return;
    const version = editor.selectionVersion;
    const selected = files.map((file) => ({ localId: createId(), file }));
    const isCurrentSelection = () => isActive(editor) && editor.selectionVersion === version;
    publish(editor, { ...editor.draft, pendingSelections: editor.draft.pendingSelections + 1 });
    const addition = editor.preparing.then(async () => {
      if (!isCurrentSelection()) return;
      const result = await selectPostPhotos(editor.draft.photos, selected, preparePhoto);
      if (!isCurrentSelection()) return;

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

  async function retry(photo: NewPostPhoto<File>) {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    const failed = editor.draft.photos.find((item) => matchesPhoto(item, photo));
    if (failed?.kind !== "new" || failed.status !== "failed") return;
    if (failed.assetId !== null) await cancel(failed.assetId);
    if (!isActive(editor) || !editor.draft.photos.includes(failed)) return;

    const { localId, file } = failed;
    replacePhoto(editor, { kind: "new", localId, file, status: "prepared", assetId: null, submitted: false });
    void uploadPrepared(editor);
  }

  function remove(key: PostPhotoKey) {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    const photo = editor.draft.photos.find((item) => matchesPhoto(item, key));
    if (!photo) return;
    const previewUrls = new Map(editor.draft.previewUrls);
    if (photo.kind === "new") {
      // 발급 중이면 id를 받은 뒤 취소할 수 있도록 응답을 기다린다.
      if (photo.assetId !== null && editor.upload?.localId === photo.localId) editor.upload.controller.abort();
      const url = previewUrls.get(photo.localId);
      if (url) URL.revokeObjectURL(url);
      previewUrls.delete(photo.localId);
      for (const assetId of getPostPhotoCancellationIds([photo])) void cancel(assetId);
    }
    publish(editor, { ...editor.draft, photos: removePostPhoto(editor.draft.photos, key), previewUrls, notices: [] });
  }

  function move(key: PostPhotoKey, direction: "forward" | "backward") {
    const editor = current.current;
    if (!editor || !isActive(editor)) return;
    publish(editor, { ...editor.draft, photos: movePostPhoto(editor.draft.photos, key, direction) });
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
    saveState: saveStateOf(draft),
    initialize, add, retry, remove, move,
    markSubmitted: () => setSubmitted(true),
    releaseSubmitted: () => setSubmitted(false),
  };
}
