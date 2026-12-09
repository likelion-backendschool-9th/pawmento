import type { PostInput } from "../types/post.ts";

type PostEditorContent = Pick<PostInput, "category" | "title" | "body"> & {
  attachmentIds: readonly string[];
};

export function canSubmitPost({
  current,
  original,
  photosReady,
  busy,
}: {
  current: PostEditorContent;
  original?: PostEditorContent;
  photosReady: boolean;
  busy: boolean;
}): boolean {
  const title = current.title.trim();
  const body = current.body.trim();
  if (busy || !photosReady || !current.category || !title || !body) return false;
  if (!original) return true;

  return current.category !== original.category ||
    title !== original.title.trim() ||
    body !== original.body.trim() ||
    current.attachmentIds.length !== original.attachmentIds.length ||
    current.attachmentIds.some((id, index) => id !== original.attachmentIds[index]);
}
