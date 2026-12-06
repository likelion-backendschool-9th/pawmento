import type { PostInput } from "../types/post.ts";

type PostDraft = Readonly<Pick<PostInput, "category" | "title" | "body"> & { error: string }>;

const drafts = new Map<string, PostDraft>();

export function postDraftKey(accountId: string, sessionGeneration: number, postId?: string) {
  return JSON.stringify([accountId, sessionGeneration, postId ?? "new"]);
}

export function savePostDraft(key: string, draft: PostDraft) {
  drafts.set(key, draft);
  return draft;
}

export function peekPostDraft(key: string) {
  return drafts.get(key);
}

export function postDraftToDiscard(draft: PostDraft | undefined, formMounted: boolean) {
  return formMounted ? draft : undefined;
}

export function takePostDraft(key: string, expected?: PostDraft) {
  const draft = drafts.get(key);
  if (expected !== undefined && draft !== expected) return;
  drafts.delete(key);
  return draft;
}
