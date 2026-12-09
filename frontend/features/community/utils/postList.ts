import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { PostCategory, PostPage, PostSummary } from "../types/post.ts";

// 주소의 카테고리가 서버 카테고리에 없거나 비어 있으면 첫 카테고리를 쓴다(#104-S12).
export function pickCategory(
  categories: PostCategory[],
  requested: string | null | undefined,
): string | undefined {
  return (
    categories.find((category) => category.code === requested)?.code ??
    categories[0]?.code
  );
}

// 다음 페이지를 뒤에 붙인다. 그사이 새 글이 올라와 경계의 글이 다시 오면 한 번만 둔다(#104-S13).
export function appendPosts(
  current: PostSummary[],
  next: PostSummary[],
): PostSummary[] {
  const seen = new Set(current.map((post) => post.id));
  const posts = [...current];
  for (const post of next) {
    if (seen.has(post.id)) continue;
    seen.add(post.id);
    posts.push(post);
  }
  return posts;
}

export type LoadedPostList = PostPage & { pageCount: number };

export type PostListState =
  | { kind: "initial" }
  | { kind: "loading"; loaded: LoadedPostList | null }
  | { kind: "ready"; loaded: LoadedPostList }
  | { kind: "error"; loaded: LoadedPostList | null; cause: unknown };

export function isPostListAccessLost(cause: unknown) {
  return cause instanceof ApplicationError &&
    (cause.code === "UNAUTHORIZED" || cause.code === "PET_REQUIRED");
}

export function createPostListRequest({
  category,
  restore,
  fetchPage,
  onChange,
}: {
  category: string;
  restore?: PostListPosition;
  fetchPage: (input: { category: string; cursor?: string }) => Promise<PostPage>;
  onChange: (state: PostListState) => void;
}) {
  let state: PostListState = { kind: "initial" };
  let cancelled = false;
  let position = restore;

  function publish(next: PostListState) {
    state = next;
    onChange(next);
  }

  return {
    cancel() { cancelled = true; },
    async load(retry = false) {
      if (cancelled || state.kind === "loading" || (state.kind === "error") !== retry) return;
      if (state.kind === "ready" && !state.loaded.nextCursor) return;

      let loaded = state.kind === "initial" ? null : state.loaded;
      publish({ kind: "loading", loaded });
      try {
        do {
          const page = await fetchPage({ category, cursor: loaded?.nextCursor ?? undefined });
          if (cancelled) return;
          loaded = {
            ...page,
            posts: appendPosts(loaded?.posts ?? [], page.posts),
            pageCount: (loaded?.pageCount ?? 0) + 1,
          };
        } while (position && needsAnotherRestorePage(position, loaded));
        position = undefined;
        publish({ kind: "ready", loaded });
      } catch (cause) {
        if (cancelled) return;
        if (isPostListAccessLost(cause)) {
          position = undefined;
          loaded = null;
        }
        publish({ kind: "error", loaded, cause });
      }
    },
  };
}

export type PostListPosition = {
  ids: string[];
  anchorId: string;
  offset: number;
  pageCount: number;
};

export function findPostListAnchor(position: PostListPosition, posts: PostSummary[]) {
  const visible = new Set(posts.filter((post) => !post.hidden).map((post) => post.id));
  const index = position.ids.indexOf(position.anchorId);
  if (index === -1) return undefined;
  return position.ids.slice(index).find((id) => visible.has(id)) ??
    position.ids.slice(0, index).reverse().find((id) => visible.has(id));
}

function needsAnotherRestorePage(position: PostListPosition, loaded: LoadedPostList) {
  if (!loaded.nextCursor) return false;
  if (loaded.pageCount < position.pageCount) return true;

  const match = findPostListAnchor(position, loaded.posts);
  if (match && Number(match) <= Number(position.anchorId)) return false;

  // 서버는 글 번호 내림차순으로 현재 커서보다 작은 글을 반환한다.
  // 이전 목록의 다음 글이 남아 있을 수 있는 동안 새 커서를 따라간다.
  return Number(loaded.nextCursor) > Number(position.ids.at(-1));
}
