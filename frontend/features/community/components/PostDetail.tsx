"use client";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { PointerEvent, ReactNode } from "react";
import { Photo } from "@/components/Photo";
import { PhotoAttachmentCarousel } from "@/components/PhotoAttachmentCarousel";
import { Icon } from "@/components/Icon";
import { isPhotoBackdropClick } from "@/lib/photoInteractions";
import { useApp } from "@/app/AppProvider";
import { categories } from "@/features/community/utils/categories";
import { isMine } from "@/features/community/utils/ownership";
import type { Post } from "@/features/community/types/community";
import type { HiddenPostDetail, PublicPostDetail } from "@/features/community/types/post";
import type { CommentApi } from "@/features/community/api/commentApi";
import type { PostApi } from "@/features/community/api/postApi";
import {
  communityFailure,
  type PostVisibility,
  useCommunityPetRecheck,
  useLoginRedirect,
  usePost,
  usePostActions,
  usePostReactions,
} from "@/features/community/hooks/usePosts";
import type { ReportApi } from "@/features/report/api/reportApi";
import { PostReportDialog } from "@/features/report/components/PostReportDialog";
import { useLife } from "@/features/shell/hooks/useLife";
import {
  LifeEmpty,
  LifeStatus,
  lifeStyles as s,
} from "@/features/shell/components/LifeUi";
import { ServerPostComments } from "./ServerPostComments";
import { PostAuthorAvatar } from "./PostAuthorAvatar";
import styles from "./PostDetail.module.css";
import { authorFeedHref, authorLabel } from "../utils/author";
export function PostDetail({ post }: { post: Post }) {
  const life = useLife();
  const router = useRouter();
  const dialog = useRef<HTMLDialogElement>(null);
  const commentsSection = useRef<HTMLElement>(null);
  const commentInput = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    const focusComments = () => {
      if (window.location.hash !== "#comments") return;
      commentsSection.current?.scrollIntoView({ block: "start" });
      commentInput.current?.focus({ preventScroll: true });
    };
    focusComments();
    window.addEventListener("hashchange", focusComments);
    return () => window.removeEventListener("hashchange", focusComments);
  }, [post.id]);
  const [comment, setComment] = useState("");
  const [editing, setEditing] = useState<string>();
  const [editBody, setEditBody] = useState("");
  const current = life.state?.posts.find((item) => item.id === post.id) ?? post;
  const comments =
    life.state?.comments.filter((item) => item.postId === post.id) ?? [];
  async function remove() {
    if (!confirm("이 게시글과 댓글을 삭제할까요?")) return;
    const result = await life.run(async () => {
      await life.app.dependencies.life.deletePost(life.actor, post.id);
      return true;
    }, "게시글을 삭제했어요.");
    if (result) router.push(`/community?category=${current.category}`);
  }
  return (
    <div className={s.reading}>
      <Link
        href={`/community?category=${current.category}`}
        className="text-link"
      >
        ← {categories[current.category]}
      </Link>
      <article className={s.article}>
        <span className="badge">{categories[current.category]}</span>
        <h1>{current.title}</h1>
        <div className={s.articleMeta}>
          <span>
            {current.author} ·{" "}
            {new Date(current.createdAt).toLocaleString("ko-KR")}
          </span>
          {isMine(current.authorId, life.actor.id) && (
            <span>
              <Link href={`/community/${current.id}/edit`}>수정</Link>
              <button onClick={() => void remove()}>삭제</button>
            </span>
          )}
        </div>
        {current.photoUrl && (
          <Photo
            src={current.photoUrl}
            alt={current.title}
            className={s.articlePhoto}
          />
        )}
        <p className={s.articleBody}>{current.body}</p>
        <div className={s.articleActions}>
          <button
            aria-pressed={current.likes.includes(life.actor.id)}
            disabled={life.busy}
            onClick={() =>
              void life.run(() =>
                life.app.dependencies.life.togglePost(
                  life.actor,
                  post.id,
                  "likes",
                ),
              )
            }
          >
            <Icon name="heart" />
            좋아요 {current.likes.length}
          </button>
          <button
            aria-pressed={current.bookmarks.includes(life.actor.id)}
            disabled={life.busy}
            onClick={() =>
              void life.run(() =>
                life.app.dependencies.life.togglePost(
                  life.actor,
                  post.id,
                  "bookmarks",
                ),
              )
            }
          >
            <Icon name="bookmark" />
            {current.bookmarks.includes(life.actor.id) ? "북마크됨" : "북마크"}
          </button>
          <button
            className="text-link"
            onClick={() => dialog.current?.showModal()}
          >
            신고하기
          </button>
        </div>
      </article>
      <LifeStatus error={life.error} />
      <section id="comments" ref={commentsSection} className={s.panel}>
        <h2>
          함께 나눈 말 <span>{comments.length}</span>
        </h2>
        <form
          onSubmit={async (event) => {
            event.preventDefault();
            const result = await life.run(
              () =>
                life.app.dependencies.life.saveComment(
                  life.actor,
                  post.id,
                  comment,
                ),
              "댓글을 남겼어요.",
            );
            if (result) setComment("");
          }}
          className={s.commentForm}
        >
          <textarea
            required
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            rows={3}
            maxLength={1000}
            placeholder="따뜻한 한마디를 남겨주세요."
            aria-label="댓글 내용"
            ref={commentInput}
          />
          <button className="button primary" disabled={life.busy}>
            댓글 남기기
          </button>
        </form>
        <div>
          {comments.map((item) => (
            <div key={item.id} className={s.comment}>
              <header>
                <strong>{item.author}</strong>
                <small>
                  {new Date(item.createdAt).toLocaleDateString("ko-KR")}
                </small>
                {isMine(item.authorId, life.actor.id) && (
                  <span>
                    <button
                      onClick={() => {
                        setEditing(item.id);
                        setEditBody(item.body);
                      }}
                    >
                      수정
                    </button>
                    <button
                      onClick={() => {
                        if (confirm("댓글을 삭제할까요?"))
                          void life.run(() =>
                            life.app.dependencies.life.deleteComment(
                              life.actor,
                              item.id,
                            ),
                          );
                      }}
                    >
                      삭제
                    </button>
                  </span>
                )}
              </header>
              {editing === item.id ? (
                <form
                  onSubmit={async (event) => {
                    event.preventDefault();
                    const result = await life.run(() =>
                      life.app.dependencies.life.saveComment(
                        life.actor,
                        post.id,
                        editBody,
                        item.id,
                      ),
                    );
                    if (result) setEditing(undefined);
                  }}
                >
                  <textarea
                    value={editBody}
                    onChange={(event) => setEditBody(event.target.value)}
                    required
                    maxLength={1000}
                    aria-label="댓글 수정"
                  />
                  <button className="button secondary" disabled={life.busy}>
                    수정 저장
                  </button>
                  <button
                    type="button"
                    className="text-link"
                    onClick={() => setEditing(undefined)}
                  >
                    취소
                  </button>
                </form>
              ) : (
                <p>{item.body}</p>
              )}
            </div>
          ))}
        </div>
      </section>
      <dialog ref={dialog} className="dialog">
        <h2>게시글 신고</h2>
        <p>브라우저 데모의 신고 처리 목록에 접수됩니다.</p>
        <form
          onSubmit={async (event) => {
            event.preventDefault();
            const reason = String(
              new FormData(event.currentTarget).get("reason"),
            );
            const result = await life.run(async () => {
              await life.app.dependencies.life.reportPost(
                life.actor,
                post.id,
                reason,
              );
              return true;
            }, "신고를 접수했어요.");
            if (result) dialog.current?.close();
          }}
          className="form-stack"
        >
          <label>
            신고 사유
            <textarea name="reason" required maxLength={500} rows={4} />
          </label>
          <LifeStatus error={life.error} />
          <div className="dialog-actions">
            <button
              type="button"
              className="button secondary"
              onClick={() => dialog.current?.close()}
            >
              취소
            </button>
            <button className="button primary" disabled={life.busy}>
              신고 접수
            </button>
          </div>
        </form>
      </dialog>
    </div>
  );
}

export function PostNotFound() {
  return (
    <LifeEmpty
      title="게시글을 찾을 수 없어요"
      body="삭제되었거나 운영 처리된 글이에요."
      href="/community"
      action="목록으로"
    />
  );
}

export function HiddenPostNotice({ post, children }: { post: HiddenPostDetail; children?: ReactNode }) {
  return (
    <div className={s.reading}>
      <article className={s.article}>
        <h1>{post.title}</h1>
        <p className={s.articleBody}>{post.hiddenNotice}</p>
        {children}
      </article>
    </div>
  );
}

function ServerPostReactions({ api, post, checkForHiddenPost }: {
  api: PostApi;
  post: PublicPostDetail;
  checkForHiddenPost: () => Promise<PostVisibility>;
}) {
  const { reaction, busy, toggle } = usePostReactions(api, post, checkForHiddenPost);
  return (
    <div className={styles.actions} role="group" aria-label="게시글 반응 및 조회수">
      <button
        className={styles.action}
        type="button"
        aria-label={`좋아요 ${reaction.likeCount}개`}
        aria-pressed={reaction.liked}
        aria-disabled={busy}
        onClick={() => void toggle("like")}
      >
        <Icon name="heart" size={18} />
        <span>{reaction.likeCount}</span>
      </button>
      <span className={styles.views}>
        <Icon name="eye" size={18} />
        <span><span className="visually-hidden">조회수 </span>{post.viewCount}</span>
      </span>
      <button
        className={styles.action}
        type="button"
        aria-label="북마크"
        aria-pressed={reaction.bookmarked}
        aria-disabled={busy}
        onClick={() => void toggle("bookmark")}
      >
        <Icon name="bookmark" size={17} />
      </button>
    </div>
  );
}

// 가입·로그인한 회원의 상세(#104-S4). 작성자에게는 수정·삭제, 다른 회원에게는 신고하기를 보여 준다(#600).
export function ServerPostDetail({
  posts: api,
  comments,
  postId,
  reports,
}: {
  posts: PostApi;
  comments: CommentApi;
  postId: string;
  reports: ReportApi;
}) {
  const app = useApp();
  const router = useRouter();
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  const loaded = usePost(api, postId, { refreshOnCommentChange: true });
  const actions = usePostActions(api);
  const reportDialog = useRef<HTMLDialogElement>(null);
  const reportButton = useRef<HTMLButtonElement>(null);
  const deleteDialog = useRef<HTMLDialogElement>(null);
  const deleteTitleId = useId();
  const deleteDescriptionId = useId();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const registeredView = useRef<string>(undefined);
  const post = loaded.post;
  const viewPostId = loaded.hasPublicServerResult && loaded.status === "found" && post?.hidden === false
    ? post.id
    : undefined;

  useLayoutEffect(() => {
    if (viewPostId === undefined || registeredView.current === viewPostId) return;

    const registerWhenVisible = () => {
      if (document.visibilityState !== "visible") return;
      document.removeEventListener("visibilitychange", registerWhenVisible);
      registeredView.current = viewPostId;
      void api.registerView(viewPostId).catch(() => {});
    };

    document.addEventListener("visibilitychange", registerWhenVisible);
    registerWhenVisible();
    return () => document.removeEventListener("visibilitychange", registerWhenVisible);
  }, [api, viewPostId]);

  if (loaded.status === "missing") return <PostNotFound />;
  if (loaded.status === "error")
    return (
      <div className="form-stack">
        <LifeStatus error={loaded.error} />
        <button className="button secondary" onClick={loaded.retry}>
          다시 시도
        </button>
      </div>
    );
  if (!post) return <LifeStatus loading />;
  const mine = isMine(post.authorId, app.account?.id);
  const authorHref = authorFeedHref(post.author, mine);
  const listHref = `/community?category=${encodeURIComponent(post.category)}`;
  async function remove(postId: string) {
    setBusy(true);
    setError("");
    try {
      await actions.remove(postId);
      app.notify("게시글을 삭제했어요.");
      router.push(listHref);
    } catch (cause) {
      communityFailure(cause, {
        toLogin,
        recheckPet,
        showError: () => setError(cause instanceof Error ? cause.message : "삭제하지 못했어요."),
      });
    } finally {
      setBusy(false);
    }
  }
  if (post.hidden) {
    return (
      <HiddenPostNotice post={post}>
        <div className={s.articleMeta}>
          <button type="button" disabled={busy} onClick={() => {
            if (confirm("이 게시글을 삭제할까요?")) void remove(post.id);
          }}>
            삭제
          </button>
        </div>
        <LifeStatus error={error} />
      </HiddenPostNotice>
    );
  }
  return (
    <div className={styles.detail}>
      <Link href={listHref} className={styles.backLink} aria-label={`${post.categoryName} 목록으로 돌아가기`}>
        <span aria-hidden="true"><Icon name="arrow" size={17} /></span>
        목록
      </Link>
      <article className={styles.article}>
        <header className={styles.postHeader}>
          <h1>{post.title}</h1>
          <div className={styles.postMeta}>
            <div className={styles.postAuthor}>
              <PostAuthorAvatar photoUrl={post.authorAvatarUrl} />
              <div className={styles.postAuthorInfo}>
                <strong>{authorHref ? (
                  <Link href={authorHref}>{authorLabel(post.author)}</Link>
                ) : authorLabel(post.author)}</strong>
                <time dateTime={post.createdAt}>{new Date(post.createdAt).toLocaleDateString("ko-KR")}</time>
              </div>
            </div>
            {mine ? (
              <div className={styles.ownerActions} role="group" aria-label="내 게시글 관리">
                <Link className={styles.postAction} href={`/community/${post.id}/edit`}><span>수정</span></Link>
                <button
                  className={`${styles.postAction} ${styles.deleteAction}`}
                  type="button"
                  disabled={busy}
                  onClick={() => deleteDialog.current?.showModal()}
                >
                  <span>삭제</span>
                </button>
              </div>
            ) : (
              <button ref={reportButton} className={styles.postAction} type="button" onClick={() => reportDialog.current?.showModal()}>
                <span>신고</span>
              </button>
            )}
          </div>
        </header>
        <p className={styles.body}>{post.body}</p>
        {post.attachments.length > 0 && <PostDetailPhotos key={post.id} attachments={post.attachments} />}
        <ServerPostReactions
          key={`${app.sessionGeneration}:${post.id}`}
          api={api}
          post={post}
          checkForHiddenPost={loaded.checkForHiddenPost}
        />
      </article>
      <LifeStatus error={error} />
      <ServerPostComments
        key={`${post.id}:${app.account?.id}`}
        api={comments}
        post={post}
        commentRefresh={loaded.commentRefresh}
        getCommentRefresh={loaded.getCommentRefresh}
        countRevision={loaded.commentCountRevision}
        checkForHiddenPost={loaded.checkForHiddenPost}
      />
      {mine ? (
        <dialog
          className="dialog"
          ref={deleteDialog}
          aria-labelledby={deleteTitleId}
          aria-describedby={deleteDescriptionId}
        >
          <h2 id={deleteTitleId}>게시글을 삭제할까요?</h2>
          <p id={deleteDescriptionId}>삭제한 게시글은 되돌릴 수 없어요.</p>
          <form method="dialog" className="dialog-actions">
            <button className="button secondary" type="submit">취소</button>
            <button className="button destructive" type="submit" onClick={() => void remove(post.id)}>삭제</button>
          </form>
        </dialog>
      ) : (
        <PostReportDialog
          dialogRef={reportDialog}
          returnFocusRef={reportButton}
          postId={post.id}
          postTitle={post.title}
          reports={reports}
          onLoginRequired={toLogin}
          notify={app.notify}
        />
      )}
    </div>
  );
}

function isPhotoBackdropPointer(event: PointerEvent<HTMLDialogElement>): boolean {
  if (event.target !== event.currentTarget) return false;
  const { left, right, top, bottom } = event.currentTarget.getBoundingClientRect();
  return event.clientX < left || event.clientX >= right || event.clientY < top || event.clientY >= bottom;
}

function PostDetailPhotos({ attachments }: { attachments: PublicPostDetail["attachments"] }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement | null>(null);
  const backdropPress = useRef<{ pointerId: number; endedOnBackdrop: boolean } | null>(null);
  const [opened, setOpened] = useState<{ src: string; alt: string } | null>(null);

  useLayoutEffect(() => {
    if (opened && dialog.current && !dialog.current.open) dialog.current.showModal();
  }, [opened]);

  useLayoutEffect(() => {
    const node = dialog.current;
    return () => node?.close();
  }, []);

  return (
    <div className={styles.attachments}>
      <PhotoAttachmentCarousel readOnly
        photos={attachments.map(({ assetId, contentUrl }) => ({ id: assetId, src: contentUrl }))}
        onPhotoOpen={(index, button) => {
          const photo = attachments[index];
          if (!photo) return;
          trigger.current = button;
          setOpened({ src: photo.contentUrl, alt: `${index + 1}번째 사진` });
        }}
      />
      <dialog ref={dialog} className={styles.photoZoom} aria-label="첨부 사진 크게 보기"
        onPointerDown={(event) => {
          if (!event.isPrimary || event.button !== 0) return;
          backdropPress.current = isPhotoBackdropPointer(event)
            ? { pointerId: event.pointerId, endedOnBackdrop: false }
            : null;
        }}
        onPointerUp={(event) => {
          const press = backdropPress.current;
          if (press?.pointerId === event.pointerId) press.endedOnBackdrop = isPhotoBackdropPointer(event);
        }}
        onPointerCancel={(event) => {
          if (backdropPress.current?.pointerId === event.pointerId) backdropPress.current = null;
        }}
        onClick={(event) => {
          const press = backdropPress.current;
          backdropPress.current = null;
          if (isPhotoBackdropClick({
            startedOnBackdrop: press !== null,
            endedOnBackdrop: press?.endedOnBackdrop ?? false,
            clickedDialog: event.target === event.currentTarget,
          })) event.currentTarget.close();
        }}
        onClose={() => {
          backdropPress.current = null;
          setOpened(null);
          trigger.current?.focus({ preventScroll: true });
          trigger.current = null;
        }}>
        <button type="button" aria-label="사진 닫기" onClick={() => dialog.current?.close()}>
          <Icon name="close" size={20} />
        </button>
        {opened && <Image src={opened.src} overrideSrc={opened.src} alt={opened.alt} width={720} height={450} unoptimized />}
      </dialog>
    </div>
  );
}
