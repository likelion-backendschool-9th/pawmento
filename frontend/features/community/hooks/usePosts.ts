"use client";
import { useCallback, useEffect, useLayoutEffect, useRef, useState, useSyncExternalStore } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "@/lib/application/ApplicationError";
import type { PostApi } from "@/features/community/api/postApi";
import { selectCommunitySource } from "@/features/community/source";
import type {
  PostBookmark,
  PostCategory,
  PostDetail,
  PostLike,
  PublicPostDetail,
} from "@/features/community/types/post";
import {
  createPostListRequest,
  isPostListAccessLost,
  pickCategory,
  type PostListPosition,
  type PostListState,
} from "@/features/community/utils/postList";
import {
  clearPostListPosition,
  readPostListPosition,
  savePostListPosition,
} from "@/features/community/hooks/postListHistory";
import { useOptionalSelectedPetContext } from "@/features/pet/hooks/SelectedServerPet";
import { hasNoPet } from "@/features/pet/utils/emptyPetEntry";
import type { createServerPetSelection } from "@/features/pet/utils/serverPetSelection";

// 로그인한 계정을 보고 서버 글과 브라우저 데모 중 무엇을 쓸지 고른다(#104-S9).
export function useCommunitySource() {
  const { account, dependencies } = useApp();
  return selectCommunitySource({
    account,
    server: dependencies,
    demo: dependencies.life,
  });
}

function message(cause: unknown, fallback: string) {
  return cause instanceof Error ? cause.message : fallback;
}

export function isLoginRequired(cause: unknown) {
  return cause instanceof ApplicationError && cause.code === "UNAUTHORIZED";
}

export async function communityFailure(
  cause: unknown,
  { toLogin, recheckPet, showError }: {
    toLogin: () => void;
    recheckPet: () => Promise<boolean>;
    showError: () => void;
  },
) {
  if (isLoginRequired(cause)) return toLogin();
  if (cause instanceof ApplicationError && cause.code === "PET_REQUIRED") {
    try {
      // 0마리로 확인된 경우 진입 가드가 첫 선택 화면으로 보낸다.
      if (!(await recheckPet())) return;
    } catch {
      return showError();
    }
  }
  showError();
}

type CommunityPetSelection = Pick<
  ReturnType<typeof createServerPetSelection>,
  "resolve" | "getSnapshot" | "getRecheckSnapshot"
>;

export async function recheckCommunityPet(selection: CommunityPetSelection) {
  await selection.resolve();
  return !hasNoPet(selection.getSnapshot(), selection.getRecheckSnapshot());
}

export function useCommunityPetRecheck() {
  const { resolve, getSnapshot, getRecheckSnapshot } = useOptionalSelectedPetContext() ?? {};
  return useCallback(async () => {
    if (!resolve || !getSnapshot || !getRecheckSnapshot) return true;
    return recheckCommunityPet({ resolve, getSnapshot, getRecheckSnapshot });
  }, [resolve, getSnapshot, getRecheckSnapshot]);
}

export function isNotFound(cause: unknown) {
  return cause instanceof ApplicationError && cause.code === "NOT_FOUND";
}

// 쿠키가 만료돼 401을 받으면 로그인 화면으로 보내고, 로그인 뒤 지금 화면으로 돌아오게 한다.
// 주소는 부를 때 읽는다. 주소를 의존값으로 두면 탭을 바꿀 때마다 카테고리를 다시 받는다.
export function useLoginRedirect() {
  const router = useRouter();
  return useCallback(() => {
    const here = window.location.pathname + window.location.search;
    router.replace(`/sign-in?returnTo=${encodeURIComponent(here)}`);
  }, [router]);
}

// 저장·삭제한 글을 화면끼리 나눈다. Next는 지나온 화면을 숨겨 두었다가 다시 보이므로,
// 알리지 않으면 돌아간 목록과 상세에 고치기 전 글이나 지운 글이 남는다.
// 값이 null이면 서버에서 찾을 수 없는 글이다. 사본은 로그인 세션별로 둔다.
const changedPosts = new Map<string, PostDetail | null>();
const editRevisions = new Map<string, number>();
type ReactionChange<T> = { value: T; revision: number };
const changedLikes = new Map<string, ReactionChange<PostLike>>();
const changedBookmarks = new Map<string, ReactionChange<PostBookmark>>();
const commentRefreshRevisions = new Map<string, number>();
let postRevision = 0;
let listRevision = 0;
const listeners = new Set<() => void>();

export function getPostRevision() {
  return postRevision;
}

function changedKey(accountId: string | undefined, generation: number, postId: string) {
  return `${generation}:${accountId ?? ""}:${postId}`;
}

function notifyPostListeners() {
  postRevision += 1;
  for (const listener of listeners) listener();
}

function publish(key: string, post: PostDetail | null | undefined, {
  edited,
  refreshList = true,
}: { edited?: boolean; refreshList?: boolean } = {}) {
  if (post !== undefined) changedPosts.set(key, post);
  if (edited) editRevisions.set(key, postRevision + 1);
  if (refreshList) listRevision += 1;
  notifyPostListeners();
}

// 조회 요청을 보낸 뒤 확정된 반응만 서버 응답에 덧씌운다.
function reactionChangesSince(key: string, requestedAt: number) {
  const like = changedLikes.get(key);
  const bookmark = changedBookmarks.get(key);
  return {
    ...(like && like.revision > requestedAt && like.value),
    ...(bookmark && bookmark.revision > requestedAt && bookmark.value),
  };
}

function mergePostResponse(key: string, post: PublicPostDetail, {
  requestedAt,
  preserveEdit,
}: { requestedAt: number; preserveEdit: boolean }): PublicPostDetail {
  const latest = changedPosts.get(key);
  return {
    ...post,
    ...(preserveEdit && latest && !latest.hidden && (editRevisions.get(key) ?? 0) > requestedAt && {
      category: latest.category,
      categoryName: latest.categoryName,
      title: latest.title,
      body: latest.body,
      attachments: latest.attachments,
      updatedAt: latest.updatedAt,
    }),
    ...reactionChangesSince(key, requestedAt),
  };
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function usePostCommentCountChange() {
  const { account, sessionGeneration, isHttpSessionCurrent } = useApp();
  const accountId = account?.id;
  return useCallback((postId: string, refreshDetail = false) => {
    if (!accountId || !isHttpSessionCurrent(accountId, sessionGeneration)) return;
    const key = changedKey(accountId, sessionGeneration, postId);
    if (refreshDetail) commentRefreshRevisions.set(key, (commentRefreshRevisions.get(key) ?? 0) + 1);
    publish(key, undefined);
  }, [accountId, sessionGeneration, isHttpSessionCurrent]);
}

// 서버 카테고리. 받지 못하면 하드코딩한 값으로 대신하지 않고 오류와 "다시 시도"를 보인다.
export function usePostCategories(api: PostApi, onAccessLost?: () => void) {
  const [categories, setCategories] = useState<PostCategory[]>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  useEffect(() => {
    let cancelled = false;
    api
      .categories()
      .then((value) => {
        if (cancelled) return;
        setCategories(value);
        setError("");
      })
      .catch((cause) => {
        if (cancelled) return;
        if (isPostListAccessLost(cause)) onAccessLost?.();
        return communityFailure(cause, {
          toLogin,
          recheckPet,
          showError: () => {
            if (cancelled) return;
            setError(message(cause, "카테고리를 불러오지 못했어요."));
          },
        });
      });
    return () => {
      cancelled = true;
    };
  }, [api, attempt, toLogin, recheckPet, onAccessLost]);
  const retry = useCallback(() => {
    setError("");
    setAttempt((value) => value + 1);
  }, []);
  return { categories, error, retry };
}

export function usePostList(api: PostApi, requestedCategory: string | null) {
  const { account, sessionGeneration, isHttpSessionCurrent } = useApp();
  const accountId = account?.id;
  const session = accountId ? changedKey(accountId, sessionGeneration, "") : undefined;
  const { categories, error: categoryError, retry: retryCategories } =
    usePostCategories(api, clearPostListPosition);
  const category = categories && pickCategory(categories, requestedCategory);
  // 글, 댓글 수, 좋아요가 바뀌면 목록을 첫 페이지부터 다시 받는다.
  const changes = useSyncExternalStore(subscribe, () => listRevision, () => 0);
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  const request = useRef<ReturnType<typeof createPostListRequest> | null>(null);
  const pendingPosition = useRef<PostListPosition | undefined>(undefined);
  const [result, setResult] = useState<{
    category: string;
    session: string;
    changes: number;
    state: PostListState;
    position?: PostListPosition;
  }>();

  useLayoutEffect(() => {
    // 같은 방문 기록으로 돌아올 때마다 복원한다. 화면에 머무는 동안의 재조회는 위치를 다시 맞추지 않는다.
    pendingPosition.current = session && category ? readPostListPosition(session, category) : undefined;
  }, [session, category]);

  useLayoutEffect(() => {
    if (!category || !session || !accountId) return;
    let active = true;
    const current = createPostListRequest({
      category,
      restore: pendingPosition.current,
      fetchPage: api.list,
      onChange(state) {
        if (!isHttpSessionCurrent(accountId, sessionGeneration)) return;
        const publish = (next: PostListState) => {
          setResult({ category, session, changes, state: next, position: pendingPosition.current });
        };
        if (state.kind !== "error" || !isPostListAccessLost(state.cause)) {
          publish(state);
          if (state.kind === "ready") pendingPosition.current = undefined;
          return;
        }
        pendingPosition.current = undefined;
        clearPostListPosition();
        publish({ kind: "loading", loaded: null });
        void communityFailure(state.cause, {
          toLogin,
          recheckPet,
          showError: () => {
            if (active) publish(state);
          },
        });
      },
    });
    request.current = current;
    void current.load();
    return () => {
      active = false;
      current.cancel();
      request.current = null;
      // Next가 이전 화면을 보관하더라도 돌아올 때 기존 목록을 그리지 않는다.
      setResult(undefined);
    };
  }, [api, category, session, accountId, sessionGeneration, isHttpSessionCurrent, changes, toLogin, recheckPet]);

  const current = result?.category === category && result?.session === session && result?.changes === changes
    ? result
    : undefined;
  const state = current?.state;
  const loaded = state && state.kind !== "initial" ? state.loaded : null;
  const postError = state?.kind === "error"
    ? message(state.cause, loaded ? "글을 더 불러오지 못했어요." : "글을 불러오지 못했어요.")
    : "";
  return {
    categories,
    category,
    loaded,
    error: categoryError || (loaded ? "" : postError),
    moreError: loaded ? postError : "",
    loadingMore: state?.kind === "loading" && !!loaded,
    canLoadMore: state?.kind === "ready" && !!loaded?.nextCursor,
    position: state?.kind === "ready" ? current?.position : undefined,
    loadMore: useCallback(() => void request.current?.load(), []),
    retry: categoryError ? retryCategories : () => void request.current?.load(true),
    savePosition: (position: PostListPosition) => {
      if (session && category) savePostListPosition(session, category, position);
    },
  };
}

type PostResult =
  | { key: string; kind: "found"; post: PostDetail; commentRefresh: number; requestedAt: number }
  | { key: string; kind: "error"; message: string };

export type PostVisibility = "public" | "hidden" | "missing";

// 상세와 수정 폼이 쓰는 글 하나(#104-S4, S7). 404면 "missing"이다.
// 화면에 들어올 때마다 조회하고, 공개로 확인된 동안에만 공개 사본을 표시한다.
export function usePost(api: PostApi, postId: string, {
  refreshOnCommentChange = false,
}: { refreshOnCommentChange?: boolean } = {}) {
  const { account, sessionGeneration } = useApp();
  const key = changedKey(account?.id, sessionGeneration, postId);
  const [result, setResult] = useState<PostResult>();
  const [attempt, setAttempt] = useState(0);
  useSyncExternalStore(subscribe, getPostRevision, () => 0);
  const getCommentRefresh = useCallback(
    () => refreshOnCommentChange ? commentRefreshRevisions.get(key) ?? 0 : 0,
    [key, refreshOnCommentChange],
  );
  const commentRefresh = useSyncExternalStore(subscribe, getCommentRefresh, () => 0);
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  useLayoutEffect(() => () => {
    // Next가 화면을 숨겼다가 다시 열면 글을 새로 확인한다.
    setResult(undefined);
  }, [key]);

  useLayoutEffect(() => {
    const before = changedPosts.get(key);
    if (before === null) return;
    const requestedAt = postRevision;
    let cancelled = false;
    const isCurrent = () => !cancelled && getCommentRefresh() === commentRefresh;
    api
      .get(postId)
      .then((post) => {
        const latest = changedPosts.get(key);
        if (!isCurrent() || latest === null || (latest?.hidden && latest !== before)) return;
        if (post.hidden) {
          publish(key, post);
          return;
        }
        const refreshed = mergePostResponse(key, post, { requestedAt, preserveEdit: true });
        if (latest) publish(key, refreshed, { refreshList: false });
        setResult({ key, kind: "found", post: refreshed, commentRefresh, requestedAt });
      })
      .catch((cause) => {
        if (!isCurrent() || changedPosts.get(key) === null) return;
        if (isNotFound(cause)) {
          publish(key, null);
          return;
        }
        return communityFailure(cause, {
          toLogin,
          recheckPet,
          showError: () => {
            if (!isCurrent()) return;
            setResult((current) => current?.key === key && current.kind === "found"
              ? current
              : { key, kind: "error", message: message(cause, "글을 불러오지 못했어요.") });
          },
        });
      });
    return () => {
      cancelled = true;
    };
  }, [api, postId, key, commentRefresh, getCommentRefresh, attempt, toLogin, recheckPet]);
  const retry = useCallback(() => {
    setResult(undefined);
    setAttempt((value) => value + 1);
  }, []);
  const checkForHiddenPost = useCallback(async (): Promise<PostVisibility> => {
    const post = await api.get(postId).catch((cause: unknown) => {
      if (!isNotFound(cause)) throw cause;
      return null;
    });
    if (post === null) {
      publish(key, null);
      return "missing";
    }
    if (!post.hidden) return "public";
    if (changedPosts.get(key) !== null) publish(key, post);
    return "hidden";
  }, [api, key, postId]);
  const current = result?.key === key ? result : undefined;
  const changed = changedPosts.get(key);
  const post = changed?.hidden
    ? changed
    : current?.kind === "found" && changed !== null
      ? changed ?? (current.post.hidden ? current.post : {
          ...current.post,
          ...reactionChangesSince(key, current.requestedAt),
        })
      : undefined;
  const status: "loading" | "found" | "missing" | "error" =
    changed === null
      ? "missing"
      : current?.kind === "error"
        ? "error"
        : post
          ? "found"
          : "loading";
  return {
    status,
    post,
    hasPublicServerResult: current?.kind === "found" && !current.post.hidden,
    commentRefresh,
    getCommentRefresh,
    commentCountRevision: current?.kind === "found" ? current.commentRefresh : 0,
    error: current?.kind === "error" ? current.message : "",
    retry,
    checkForHiddenPost,
  };
}

// 글쓰기·수정·삭제. 성공하면 다른 화면에 알려 목록과 상세를 맞춘다.
export function usePostActions(api: PostApi) {
  const { account, sessionGeneration } = useApp();
  const accountId = account?.id;
  const create = useCallback(
    async (input: Parameters<PostApi["create"]>[0]) => {
      const postId = await api.create(input);
      publish(changedKey(accountId, sessionGeneration, postId), undefined);
      return postId;
    },
    [api, accountId, sessionGeneration],
  );
  const update = useCallback(
    async (postId: string, input: Parameters<PostApi["update"]>[1]) => {
      const requestedAt = postRevision;
      const post = await api.update(postId, input);
      const key = changedKey(accountId, sessionGeneration, postId);
      const changed = changedPosts.get(key);
      const saved = post.hidden ? post : mergePostResponse(key, post, { requestedAt, preserveEdit: false });
      if (changed !== null && !changed?.hidden) publish(key, saved, { edited: true });
      return saved;
    },
    [api, accountId, sessionGeneration],
  );
  const remove = useCallback(
    async (postId: string) => {
      await api.remove(postId);
      publish(changedKey(accountId, sessionGeneration, postId), null);
    },
    [api, accountId, sessionGeneration],
  );
  return { create, update, remove };
}

// 글을 다시 열어도 먼저 보낸 반응이 끝날 때까지 기다린다. null이면 표시를 되돌리고 오류를 처리 중이다.
const pendingReactions = new Map<string, PostLike | PostBookmark | null>();
const savingReactions = new Map<string, Set<Promise<PostLike | PostBookmark>>>();
type ReactablePost = PostLike & PostBookmark & { id: string };
type ReactionSession = { accountId: string | undefined; sessionGeneration: number };
type ReactionKind = "like" | "bookmark";

export function savePostReaction(
  api: Pick<PostApi, "setLike" | "setBookmark">,
  postId: string,
  reaction: PostLike | PostBookmark,
  { accountId, sessionGeneration }: ReactionSession,
) {
  const isLike = "liked" in reaction;
  const key = changedKey(accountId, sessionGeneration, isLike ? "like" : "bookmark");
  const request = isLike
    ? api.setLike(postId, reaction.liked)
    : api.setBookmark(postId, reaction.bookmarked);
  const requests = savingReactions.get(key) ?? new Set<Promise<PostLike | PostBookmark>>();
  requests.add(request);
  savingReactions.set(key, requests);
  const forget = () => {
    if (requests.delete(request) && requests.size === 0) savingReactions.delete(key);
  };
  void request.then(forget, forget);
  return request;
}

export async function waitForPendingReactions({ accountId, sessionGeneration }: ReactionSession, kind: ReactionKind) {
  const key = changedKey(accountId, sessionGeneration, kind);
  // 같은 계정·세션·종류에서 기다리는 동안 시작한 저장도 끝나야 목록을 조회한다.
  let requests = savingReactions.get(key);
  while (requests) {
    await Promise.allSettled(requests);
    requests = savingReactions.get(key);
  }
}

export function usePostReactionActions(api: PostApi) {
  const { account, sessionGeneration, isHttpSessionCurrent, notify } = useApp();
  const accountId = account?.id;
  const revision = useSyncExternalStore(subscribe, getPostRevision, () => 0);
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();

  function reactionFor(post: ReactablePost, requestedAt = revision) {
    const key = changedKey(accountId, sessionGeneration, post.id);
    return { ...post, ...reactionChangesSince(key, requestedAt), ...pendingReactions.get(key) };
  }

  function isBusy(postId: string) {
    return pendingReactions.has(changedKey(accountId, sessionGeneration, postId));
  }

  async function toggle(post: ReactablePost, kind: ReactionKind, {
    requestedAt = revision,
    checkForHiddenPost,
  }: { requestedAt?: number; checkForHiddenPost?: () => Promise<PostVisibility> } = {}) {
    const key = changedKey(accountId, sessionGeneration, post.id);
    const sessionCurrent = () => accountId !== undefined && isHttpSessionCurrent(accountId, sessionGeneration);
    if (pendingReactions.has(key) || !sessionCurrent()) return;
    const latest = changedPosts.get(key);
    if (checkForHiddenPost && (latest === null || latest?.hidden)) return;
    const current = reactionFor(post, requestedAt);
    const optimistic: PostLike | PostBookmark = kind === "like"
      ? { liked: !current.liked, likeCount: Math.max(0, current.likeCount + (current.liked ? -1 : 1)) }
      : { bookmarked: !current.bookmarked, bookmarkCount: Math.max(0, current.bookmarkCount + (current.bookmarked ? -1 : 1)) };
    pendingReactions.set(key, optimistic);
    notifyPostListeners();

    try {
      const saved = await savePostReaction(api, post.id, optimistic, { accountId, sessionGeneration });
      if (sessionCurrent()) {
        const confirmed = changedPosts.get(key);
        if ("liked" in saved) changedLikes.set(key, { value: saved, revision: postRevision + 1 });
        else changedBookmarks.set(key, { value: saved, revision: postRevision + 1 });
        publish(key, confirmed && !confirmed.hidden ? { ...confirmed, ...saved } : undefined, {
          refreshList: kind === "like",
        });
      }
    } catch (cause) {
      pendingReactions.set(key, null);
      notifyPostListeners();
      if (!sessionCurrent()) return;
      let failure = cause;
      if (checkForHiddenPost && isNotFound(cause)) {
        try {
          if (await checkForHiddenPost() !== "public") return;
        } catch (lookupFailure) {
          failure = lookupFailure;
        }
      }
      if (!sessionCurrent()) return;
      await communityFailure(failure, {
        toLogin,
        recheckPet,
        showError: () => {
          if (sessionCurrent()) notify(message(failure, "반응을 변경하지 못했어요."));
        },
      });
    } finally {
      pendingReactions.delete(key);
      notifyPostListeners();
    }
  }

  return { reactionFor, isBusy, toggle };
}

export function usePostReactions(api: PostApi, post: PublicPostDetail, checkForHiddenPost: () => Promise<PostVisibility>) {
  const actions = usePostReactionActions(api);
  return {
    reaction: actions.reactionFor(post),
    busy: actions.isBusy(post.id),
    toggle: (kind: ReactionKind) => actions.toggle(post, kind, { checkForHiddenPost }),
  };
}
