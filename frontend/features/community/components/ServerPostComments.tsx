"use client";

import Link from "next/link";
import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { Ref } from "react";
import { useApp } from "@/app/AppProvider";
import type { CommentApi } from "@/features/community/api/commentApi";
import {
  communityFailure,
  isNotFound,
  useCommunityPetRecheck,
  useLoginRedirect,
  usePostCommentCountChange,
  type PostVisibility,
} from "@/features/community/hooks/usePosts";
import type { Comment, CommentPage } from "@/features/community/types/comment";
import type { PublicPostDetail } from "@/features/community/types/post";
import { formatCommentDate } from "@/features/community/utils/commentDate";
import { isMine } from "@/features/community/utils/ownership";
import { displayName } from "@/features/member/types/account";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { PostAuthorAvatar } from "./PostAuthorAvatar";
import styles from "./PostDetail.module.css";

const MAX_COMMENT_LENGTH = 500;

function mergeComments(current: Comment[], incoming: Comment[]) {
  const byId = new Map(current.map((item) => [item.id, item]));
  for (const item of incoming) byId.set(item.id, item);
  return [...byId.values()].sort((a, b) => Number(a.id) - Number(b.id));
}

type ShowError = (message: string) => void;

type CommentFormProps = {
  disabled: boolean;
  busy: boolean;
  onSave: (body: string, showError: ShowError) => Promise<boolean>;
} & (
  | { kind: "create"; inputRef: Ref<HTMLTextAreaElement> }
  | { kind: "edit"; initialBody: string; onCancel: () => void }
);

function CommentForm(props: CommentFormProps) {
  const editing = props.kind === "edit";
  const [body, setBody] = useState(editing ? props.initialBody : "");
  const [serverError, setServerError] = useState("");
  const errorId = useId();
  const trimmed = body.trim();
  const lengthError = trimmed.length > MAX_COMMENT_LENGTH
    ? `댓글은 ${MAX_COMMENT_LENGTH}자 이하로 써 주세요`
    : "";
  const error = lengthError || serverError;
  const disabled = props.disabled || props.busy || !trimmed || Boolean(lengthError);

  return (
    <form
      className={editing ? undefined : styles.composer}
      onSubmit={async (event) => {
        event.preventDefault();
        if (disabled) return;
        setServerError("");
        if (await props.onSave(trimmed, setServerError)) setBody("");
      }}
    >
      <textarea
        ref={editing ? undefined : props.inputRef}
        rows={editing ? 3 : 1}
        placeholder={editing ? undefined : "댓글을 남겨보세요"}
        aria-label={editing ? "댓글 수정" : "댓글 내용"}
        aria-invalid={Boolean(error)}
        aria-describedby={error ? errorId : undefined}
        value={body}
        readOnly={props.busy}
        onChange={(event) => {
          setBody(event.target.value);
          setServerError("");
        }}
      />
      {error && <p className="error" id={errorId} role="alert">{error}</p>}
      <button
        className={editing ? "button secondary" : "button primary"}
        disabled={disabled}
      >
        {editing ? "수정 저장" : "등록"}
      </button>
      {editing && (
        <button type="button" className="text-link" disabled={props.busy} onClick={props.onCancel}>
          취소
        </button>
      )}
    </form>
  );
}

export function ServerPostComments({ api, post, commentRefresh, getCommentRefresh, countRevision, checkForHiddenPost }: {
  api: CommentApi;
  post: Pick<PublicPostDetail, "id" | "commentCount" | "authorId" | "authorAvatarUrl">;
  commentRefresh: number;
  getCommentRefresh: () => number;
  countRevision: number;
  checkForHiddenPost: () => Promise<PostVisibility>;
}) {
  const { account } = useApp();
  const postId = post.id;
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  const notifyCommentCountChange = usePostCommentCountChange();
  const commentsTitleId = useId();
  const commentInput = useRef<HTMLTextAreaElement>(null);
  const pending = useRef(false);
  const viewGeneration = useRef(0);
  const [busy, setBusy] = useState(false);
  const [page, setPage] = useState<CommentPage>();
  const [firstPageFailed, setFirstPageFailed] = useState(false);
  const [loadedRevision, setLoadedRevision] = useState<number>();
  const [count, setCount] = useState({ revision: countRevision, value: post.commentCount });
  const [editingId, setEditingId] = useState<string>();
  const [listError, setListError] = useState("");
  const [actionError, setActionError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const loaded = page !== undefined;
  const firstPageSettled = loaded || firstPageFailed;
  // 새 상세와 댓글 목록을 모두 받으면 머리의 댓글 수도 바꾼다.
  if (loadedRevision === countRevision && count.revision !== countRevision) {
    setCount({ revision: countRevision, value: post.commentCount });
  }
  // 글 상세와 댓글 목록의 응답 시점이 달라서 댓글을 다 읽으면 목록의 개수를 표시한다.
  const displayedCount = page?.nextCursor === null ? page.comments.length : count.value;
  const listRefresh = !loaded || countRevision === commentRefresh ? commentRefresh : undefined;

  const handleFailure = useCallback(
    (cause: unknown, showError: () => void) =>
      communityFailure(cause, { toLogin, recheckPet, showError }),
    [toLogin, recheckPet],
  );

  useLayoutEffect(() => () => {
    viewGeneration.current += 1;
  }, []);

  useEffect(() => {
    if (!firstPageSettled) return;
    const focusComments = () => {
      if (window.location.hash !== "#comments") return;
      const input = commentInput.current;
      input?.scrollIntoView({ block: "center" });
      input?.focus({ preventScroll: true });
    };
    focusComments();
    window.addEventListener("hashchange", focusComments);
    return () => window.removeEventListener("hashchange", focusComments);
  }, [firstPageSettled]);

  useEffect(() => {
    if (listRefresh === undefined || loadedRevision === listRefresh) return;
    let cancelled = false;
    const isCurrent = () => !cancelled && getCommentRefresh() === listRefresh;
    api.list({ postId })
      .then((first) => {
        if (!isCurrent()) return;
        setPage({ ...first, comments: mergeComments([], first.comments) });
        setLoadedRevision(listRefresh);
        setListError("");
      })
      .catch(async (cause: unknown) => {
        if (!isCurrent()) return;
        let failure = cause;
        if (isNotFound(cause)) {
          try {
            if (await checkForHiddenPost() !== "public") return;
          } catch (lookupFailure) {
            failure = lookupFailure;
          }
        }
        if (!isCurrent()) return;
        await handleFailure(failure, () => {
          if (!isCurrent() || loadedRevision !== undefined) return;
          setListError(failure instanceof Error ? failure.message : "댓글을 불러오지 못했어요.");
        });
        if (isCurrent() && loadedRevision === undefined) setFirstPageFailed(true);
      });
    return () => { cancelled = true; };
  }, [api, postId, loadedRevision, listRefresh, getCommentRefresh, attempt, checkForHiddenPost, handleFailure]);

  async function run(
    action: () => Promise<void>,
    { showError = setActionError, onNotFound }: {
      showError?: ShowError;
      onNotFound?: () => void | Promise<void>;
    } = {},
  ) {
    if (pending.current) return false;
    pending.current = true;
    setBusy(true);
    setActionError("");
    try {
      await action();
      return true;
    } catch (cause) {
      let failure = cause;
      if (onNotFound && isNotFound(cause)) {
        try {
          await onNotFound();
          return false;
        } catch (lookupFailure) {
          failure = lookupFailure;
        }
      }
      await handleFailure(failure, () => {
        showError(failure instanceof Error ? failure.message : "댓글을 처리하지 못했어요.");
      });
      return false;
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  function startCommentWrite() {
    const generation = viewGeneration.current;
    const revision = getCommentRefresh();
    const refreshPending = countRevision !== revision || loadedRevision !== revision;
    return ({ countChanged = true }: { countChanged?: boolean } = {}) => {
      const leftView = generation !== viewGeneration.current;
      // 저장과 겹친 조회는 댓글 변경이 반영되기 전 결과일 수 있다.
      const refreshDetail = leftView || refreshPending || getCommentRefresh() !== revision;
      if (countChanged || refreshDetail) notifyCommentCountChange(postId, refreshDetail);
      return { leftView, refreshDetail };
    };
  }

  async function create(body: string) {
    const finish = startCommentWrite();
    const id = await api.create(postId, body);
    const { leftView, refreshDetail } = finish();
    if (leftView) return;
    if (!refreshDetail) setCount((current) => ({ ...current, value: current.value + 1 }));
    if (!account) return;
    const created: Comment = {
      id,
      authorId: account.id,
      author: displayName(account),
      authorWithdrawn: false,
      authorAvatarUrl: post.authorId === account.id ? post.authorAvatarUrl
        : page?.comments.find((comment) => comment.authorId === account.id)?.authorAvatarUrl ?? null,
      body,
      createdAt: new Date().toISOString(),
      edited: false,
    };
    setPage((current) => current && { ...current, comments: mergeComments(current.comments, [created]) });
  }

  function loadMore() {
    const cursor = page?.nextCursor;
    if (!cursor || getCommentRefresh() !== commentRefresh) return;
    void run(async () => {
      const next = await api.list({ postId, cursor }).catch((cause: unknown) => {
        if (getCommentRefresh() === commentRefresh) throw cause;
      });
      if (!next || getCommentRefresh() !== commentRefresh) return;
      setPage((current) => current && current === page
        ? { ...next, comments: mergeComments(current.comments, next.comments) }
        : current);
    });
  }

  async function edit(commentId: string, body: string, finish: ReturnType<typeof startCommentWrite>) {
    const updated = await api.edit(postId, commentId, body);
    if (finish({ countChanged: false }).leftView) return;
    setPage((current) => current && {
      ...current,
      comments: current.comments.map((comment) => comment.id === commentId ? updated : comment),
    });
    setEditingId(undefined);
  }

  function forgetComment(commentId: string, { refreshDetail }: { refreshDetail: boolean }) {
    setPage((current) => current && {
      ...current,
      comments: current.comments.filter((comment) => comment.id !== commentId),
    });
    setEditingId((current) => current === commentId ? undefined : current);
    if (!refreshDetail) setCount((current) => ({ ...current, value: Math.max(0, current.value - 1) }));
  }

  function showMissingComment(commentId: string, finish: ReturnType<typeof startCommentWrite>) {
    const saved = finish();
    if (saved.leftView) return;
    setActionError("이미 삭제된 댓글이에요.");
    forgetComment(commentId, saved);
  }

  function remove(commentId: string) {
    if (!confirm("댓글을 삭제할까요?")) return;
    const finish = startCommentWrite();
    void run(async () => {
      await api.remove(postId, commentId);
      const saved = finish();
      if (!saved.leftView) forgetComment(commentId, saved);
    }, { onNotFound: () => showMissingComment(commentId, finish) });
  }

  const today = new Date();
  return (
    <section id="comments" className={styles.comments} aria-labelledby={commentsTitleId}>
      <h2 id={commentsTitleId}>댓글 <span>{displayedCount}</span></h2>
      <LifeStatus error={listError || actionError} loading={!loaded} />
      {listError && (
        <button type="button" className="button secondary" onClick={() => {
          setListError("");
          setAttempt((current) => current + 1);
        }}>
          다시 시도
        </button>
      )}
      {page && (
        <ol className={styles.commentList} role="list">
          {page.comments.map((item) => {
            const mine = isMine(item.authorId, account?.id);
            return (
              <li key={item.id} className={styles.comment}>
                <PostAuthorAvatar photoUrl={item.authorAvatarUrl} />
                <div className={styles.commentContent}>
                  <header className={styles.commentMeta}>
                    <strong>
                      {mine && !item.authorWithdrawn ? <Link href="/me">{item.author}</Link> : item.author}
                    </strong>
                    <time dateTime={item.createdAt}>
                      {formatCommentDate(item.createdAt, today)}
                    </time>
                    {item.edited && <span>수정됨</span>}
                    {mine && editingId !== item.id && (
                      <span className={styles.commentActions}>
                        <button type="button" disabled={busy} onClick={() => setEditingId(item.id)}>수정</button>
                        <button type="button" disabled={busy} onClick={() => remove(item.id)}>삭제</button>
                      </span>
                    )}
                  </header>
                  {mine && editingId === item.id ? (
                    <CommentForm
                      kind="edit"
                      initialBody={item.body}
                      disabled={false}
                      busy={busy}
                      onCancel={() => setEditingId(undefined)}
                      onSave={(body, showError) => {
                        const finish = startCommentWrite();
                        return run(() => edit(item.id, body, finish), {
                          showError,
                          onNotFound: async () => {
                            if (await checkForHiddenPost() === "public") showMissingComment(item.id, finish);
                          },
                        });
                      }}
                    />
                  ) : <p className={styles.commentBody}>{item.body}</p>}
                </div>
              </li>
            );
          })}
        </ol>
      )}
      {page?.nextCursor && (
        <button type="button" className="button secondary" disabled={busy} onClick={loadMore}>
          더 보기
        </button>
      )}
      <CommentForm
        kind="create"
        inputRef={commentInput}
        disabled={!loaded}
        busy={busy}
        onSave={(body, showError) => run(() => create(body), { showError })}
      />
    </section>
  );
}
