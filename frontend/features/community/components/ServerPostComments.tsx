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
import { isMine } from "@/features/community/utils/ownership";
import { displayName } from "@/features/member/types/account";
import { LifeStatus, lifeStyles as s } from "@/features/shell/components/LifeUi";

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
      className={editing ? undefined : s.commentForm}
      onSubmit={async (event) => {
        event.preventDefault();
        if (disabled) return;
        setServerError("");
        if (await props.onSave(trimmed, setServerError)) setBody("");
      }}
    >
      <textarea
        ref={editing ? undefined : props.inputRef}
        rows={3}
        placeholder={editing ? undefined : "따뜻한 한마디를 남겨주세요."}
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
        {editing ? "수정 저장" : "댓글 남기기"}
      </button>
      {editing && (
        <button type="button" className="text-link" disabled={props.busy} onClick={props.onCancel}>
          취소
        </button>
      )}
    </form>
  );
}

export function ServerPostComments({ api, post, checkForHiddenPost }: {
  api: CommentApi;
  post: Pick<PublicPostDetail, "id" | "commentCount">;
  checkForHiddenPost: () => Promise<PostVisibility>;
}) {
  const { account } = useApp();
  const postId = post.id;
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  const notifyCommentCountChange = usePostCommentCountChange();
  const commentsSection = useRef<HTMLElement>(null);
  const commentInput = useRef<HTMLTextAreaElement>(null);
  const pending = useRef(false);
  const viewGeneration = useRef(0);
  const [busy, setBusy] = useState(false);
  const [page, setPage] = useState<CommentPage>();
  const [count, setCount] = useState(post.commentCount);
  const [editingId, setEditingId] = useState<string>();
  const [listError, setListError] = useState("");
  const [actionError, setActionError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const loaded = page !== undefined;
  // 글 상세와 댓글 목록의 응답 시점이 달라서 댓글을 다 읽으면 목록의 개수를 표시한다.
  const displayedCount = page?.nextCursor === null ? page.comments.length : count;

  const handleFailure = useCallback(
    (cause: unknown, showError: () => void) =>
      communityFailure(cause, { toLogin, recheckPet, showError }),
    [toLogin, recheckPet],
  );

  useLayoutEffect(() => () => {
    viewGeneration.current += 1;
  }, []);

  useEffect(() => {
    const focusComments = () => {
      if (window.location.hash !== "#comments") return;
      commentsSection.current?.scrollIntoView({ block: "start" });
      commentInput.current?.focus({ preventScroll: true });
    };
    focusComments();
    window.addEventListener("hashchange", focusComments);
    return () => window.removeEventListener("hashchange", focusComments);
  }, []);

  useEffect(() => {
    if (loaded) return;
    let cancelled = false;
    api.list({ postId })
      .then((first) => {
        if (cancelled) return;
        setPage({ ...first, comments: mergeComments([], first.comments) });
        setListError("");
      })
      .catch((cause) => {
        if (cancelled) return;
        return handleFailure(cause, () => {
          if (cancelled) return;
          setListError(cause instanceof Error ? cause.message : "댓글을 불러오지 못했어요.");
        });
      });
    return () => { cancelled = true; };
  }, [api, postId, loaded, attempt, handleFailure]);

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

  async function create(body: string) {
    const generation = viewGeneration.current;
    const id = await api.create(postId, body);
    const leftView = generation !== viewGeneration.current;
    notifyCommentCountChange(postId, leftView);
    if (leftView) return;
    setCount((current) => current + 1);
    if (!account) return;
    const created: Comment = {
      id,
      authorId: account.id,
      author: displayName(account),
      authorWithdrawn: false,
      body,
      createdAt: new Date().toISOString(),
      edited: false,
    };
    setPage((current) => current && { ...current, comments: mergeComments(current.comments, [created]) });
  }

  function loadMore() {
    const cursor = page?.nextCursor;
    if (!cursor) return;
    void run(async () => {
      const next = await api.list({ postId, cursor });
      setPage((current) => current && {
        ...next,
        comments: mergeComments(current.comments, next.comments),
      });
    });
  }

  async function edit(commentId: string, body: string) {
    const updated = await api.edit(postId, commentId, body);
    setPage((current) => current && {
      ...current,
      comments: current.comments.map((comment) => comment.id === commentId ? updated : comment),
    });
    setEditingId(undefined);
  }

  function forgetComment(commentId: string) {
    setPage((current) => current && {
      ...current,
      comments: current.comments.filter((comment) => comment.id !== commentId),
    });
    setEditingId((current) => current === commentId ? undefined : current);
    setCount((current) => Math.max(0, current - 1));
  }

  function showMissingComment(commentId: string) {
    setActionError("이미 삭제된 댓글이에요.");
    forgetComment(commentId);
    notifyCommentCountChange(postId);
  }

  function remove(commentId: string) {
    if (!confirm("댓글을 삭제할까요?")) return;
    void run(async () => {
      const generation = viewGeneration.current;
      await api.remove(postId, commentId);
      const leftView = generation !== viewGeneration.current;
      notifyCommentCountChange(postId, leftView);
      if (!leftView) forgetComment(commentId);
    }, { onNotFound: () => showMissingComment(commentId) });
  }

  return (
    <section id="comments" ref={commentsSection} className={s.panel}>
      <h2>함께 나눈 말 <span>{displayedCount}</span></h2>
      <CommentForm
        kind="create"
        inputRef={commentInput}
        disabled={!loaded}
        busy={busy}
        onSave={(body, showError) => run(() => create(body), { showError })}
      />
      <LifeStatus error={listError || actionError} loading={!loaded} />
      {listError && (
        <button type="button" className="button secondary" onClick={() => {
          setListError("");
          setAttempt((current) => current + 1);
        }}>
          다시 시도
        </button>
      )}
      {page?.comments.map((item) => {
        const mine = isMine(item.authorId, account?.id);
        return (
          <div key={item.id} className={s.comment}>
            <header>
              <strong>
                {mine && !item.authorWithdrawn ? <Link href="/me">{item.author}</Link> : item.author}
              </strong>
              <small>
                <time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString("ko-KR")}</time>
              </small>
              {item.edited && <small>수정됨</small>}
              {mine && editingId !== item.id && (
                <span>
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
                onSave={(body, showError) => run(() => edit(item.id, body), {
                  showError,
                  onNotFound: async () => {
                    if (await checkForHiddenPost() === "public") showMissingComment(item.id);
                  },
                })}
              />
            ) : <p>{item.body}</p>}
          </div>
        );
      })}
      {page?.nextCursor && (
        <button type="button" className="button secondary" disabled={busy} onClick={loadMore}>
          더 보기
        </button>
      )}
    </section>
  );
}
