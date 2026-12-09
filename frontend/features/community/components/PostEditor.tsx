"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useId, useLayoutEffect, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { PhotoAttachmentCarousel, type PhotoSlide } from "@/components/PhotoAttachmentCarousel";
import { PhotoPicker } from "@/components/PhotoPicker";
import { RecordActionButton } from "@/components/RecordAction";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { categories } from "@/features/community/utils/categories";
import { isMine } from "@/features/community/utils/ownership";
import {
  peekPostDraft,
  postDraftKey,
  postDraftToDiscard,
  savePostDraft,
  takePostDraft,
} from "@/features/community/utils/postDraft";
import { canSubmitPost } from "@/features/community/utils/postEditorState";
import { pickCategory } from "@/features/community/utils/postList";
import { MAX_PHOTOS, PHOTO_UPLOADING_NOTICE } from "@/features/community/utils/postPhotos";
import type { Post, Category } from "@/features/community/types/community";
import type { PostApi } from "@/features/community/api/postApi";
import type { PublicPostDetail } from "@/features/community/types/post";
import { usePostPhotos } from "@/features/community/hooks/usePostPhotos";
import {
  communityFailure,
  useCommunityPetRecheck,
  useLoginRedirect,
  usePost,
  usePostActions,
  usePostCategories,
  type PostVisibility,
} from "@/features/community/hooks/usePosts";
import { HiddenPostNotice, PostNotFound } from "@/features/community/components/PostDetail";
import { useLife } from "@/features/shell/hooks/useLife";
import {
  LifeHeading,
  LifeStatus,
  LifeEmpty,
  lifeStyles as s,
} from "@/features/shell/components/LifeUi";
import styles from "./PostEditor.module.css";
export function PostEditor({ post }: { post?: Post }) {
  const search = useSearchParams();
  const requestedCategory = search.get("category");
  const initialCategory =
    post?.category ??
    (requestedCategory && Object.hasOwn(categories, requestedCategory)
      ? (requestedCategory as Category)
      : "LIFE");
  const life = useLife();
  const router = useRouter();
  const [photo, setPhoto] = useState(post?.photoUrl ?? "");
  if (post && !isMine(post.authorId, life.actor.id))
    return (
      <LifeEmpty
        title="작성자만 수정할 수 있어요"
        body="다른 보호자의 이야기를 편집할 수 없습니다."
        href="/community"
        action="돌아가기"
      />
    );
  async function save(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const value = await life.run(
      () =>
        life.app.dependencies.life.savePost(
          life.actor,
          {
            title: String(data.get("title")),
            body: String(data.get("body")),
            category: String(data.get("category")) as Category,
            photoUrl: photo,
          },
          post?.id,
        ),
      "이야기를 저장했어요.",
    );
    if (value) {
      if (!post) {
        form.reset();
        setPhoto("");
      }
      router.push(`/community/${value.id}`);
    }
  }
  return (
    <>
      <Link
        className="text-link"
        href={`/community?category=${initialCategory}`}
      >
        ← 커뮤니티
      </Link>
      <LifeHeading
        label="SHARE YOUR STORY"
        title={post ? "이야기 수정하기" : "새로운 이야기"}
        body="서로를 배려하는 마음으로 경험을 나누어 주세요."
      />
      <form className={s.editor} onSubmit={save}>
        <div className="form-stack">
          <label>
            카테고리
            <select name="category" defaultValue={initialCategory}>
              {Object.entries(categories).map(([key, label]) => (
                <option key={key} value={key}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            제목
            <input
              name="title"
              required
              maxLength={100}
              defaultValue={post?.title}
              placeholder="어떤 이야기를 나누고 싶나요?"
            />
          </label>
          <label>
            내용
            <textarea
              name="body"
              required
              maxLength={5000}
              rows={10}
              defaultValue={post?.body}
              placeholder="반려동물과 함께한 경험을 들려주세요."
            />
          </label>
          <LifeStatus error={life.error} />
          <button className="button primary" disabled={life.busy}>
            {life.busy ? "저장 중…" : "이야기 저장하기"}
          </button>
        </div>
        <PhotoPicker value={photo} onChange={setPhoto} />
      </form>
    </>
  );
}

// 가입·로그인한 회원의 글쓰기·수정(#104-S6, S7, S8). postId가 있으면 그 글을 고친다.
export function ServerPostEditor({
  posts: api,
  postId,
}: {
  posts: PostApi;
  postId?: string;
}) {
  const app = useApp();
  if (!postId) return <ServerPostFormWithCategories posts={api} />;
  return <ServerPostEditForm posts={api} postId={postId} accountId={app.account?.id} />;
}

type PostEdit = { post: PublicPostDetail; checkForHiddenPost: () => Promise<PostVisibility> };

function ServerPostFormWithCategories({ posts: api, edit }: { posts: PostApi; edit?: PostEdit }) {
  const categories = usePostCategories(api);
  if (categories.error)
    return (
      <div className="form-stack">
        <LifeStatus error={categories.error} />
        <button className="button secondary" onClick={categories.retry}>
          다시 시도
        </button>
      </div>
    );
  if (!categories.categories) return <LifeStatus loading />;
  return <ServerPostForm posts={api} categories={categories.categories} edit={edit} />;
}

function ServerPostEditForm({
  posts: api,
  postId,
  accountId,
}: {
  posts: PostApi;
  postId: string;
  accountId: string | undefined;
}) {
  const loaded = usePost(api, postId);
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
  if (!loaded.post) return <LifeStatus loading />;
  if (!isMine(loaded.post.authorId, accountId))
    return (
      <LifeEmpty
        title="작성자만 수정할 수 있어요"
        body="다른 보호자의 이야기를 편집할 수 없습니다."
        href="/community"
        action="돌아가기"
      />
    );
  if (loaded.post.hidden) return <HiddenPostNotice post={loaded.post} />;
  return (
    <ServerPostFormWithCategories
      key={loaded.post.id}
      posts={api}
      edit={{ post: loaded.post, checkForHiddenPost: loaded.checkForHiddenPost }}
    />
  );
}

function readPostFields(form: HTMLFormElement) {
  const data = new FormData(form);
  return {
    category: String(data.get("category") ?? ""),
    title: String(data.get("title") ?? ""),
    body: String(data.get("body") ?? ""),
  };
}

const BODY_MAX_LENGTH = 5000;
const formatCount = new Intl.NumberFormat("ko-KR");

function ServerPostForm({
  posts: api,
  categories,
  edit,
}: {
  posts: PostApi;
  categories: { code: string; name: string }[];
  edit?: PostEdit;
}) {
  const post = edit?.post;
  const app = useApp();
  const accountId = app.account?.id;
  const draftKey = accountId && postDraftKey(accountId, app.sessionGeneration, post?.id);
  const router = useRouter();
  const search = useSearchParams();
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();
  const actions = usePostActions(api);
  const uploads = usePostPhotos();
  const { initialize, saveState, markSubmitted, releaseSubmitted, completeSave } = uploads;
  const savedAttachments = useRef(post?.attachments ?? []);
  const mounted = useRef(false);
  const submitting = useRef(false);
  const [restoredDraft] = useState(() => draftKey ? peekPostDraft(draftKey) : undefined);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(restoredDraft?.error ?? "");
  const listCategory = pickCategory(categories, search.get("category")) ?? "";
  const listCategoryName = categories.find((item) => item.code === listCategory)?.name ?? "커뮤니티";
  const [original] = useState(() => post && {
    category: post.category,
    title: post.title,
    body: post.body,
    attachmentIds: post.attachments.map((photo) => photo.assetId),
  });
  const [category, setCategory] = useState(restoredDraft?.category ?? post?.category ?? listCategory);
  const [title, setTitle] = useState(restoredDraft?.title ?? post?.title ?? "");
  const [body, setBody] = useState(restoredDraft?.body ?? post?.body ?? "");
  const [categoryOpen, setCategoryOpen] = useState(false);
  const categoryTrigger = useRef<HTMLButtonElement>(null);
  const bodyInput = useRef<HTMLTextAreaElement>(null);
  const categoryId = useId();
  const bodyCountId = useId();
  const categoryName = categories.find((item) => item.code === category)?.name ?? category;
  const canSubmit = canSubmitPost({
    current: { category, title, body, attachmentIds: saveState.canSave ? saveState.attachmentIds : [] },
    original,
    photosReady: saveState.canSave,
    busy,
  });
  useLayoutEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  useLayoutEffect(() => initialize(savedAttachments.current), [initialize]);
  useLayoutEffect(() => {
    // 렌더링을 다시 시도해도 초안이 남도록 폼이 화면에 붙은 뒤에 꺼낸다.
    if (draftKey && restoredDraft) takePostDraft(draftKey, restoredDraft);
  }, [draftKey, restoredDraft]);

  function closeCategories() {
    setCategoryOpen(false);
    categoryTrigger.current?.focus();
  }

  // 실패하면 폼을 그대로 두어 입력한 제목·본문·카테고리를 지우지 않는다(#104-S8).
  async function save(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting.current || !canSubmit || !saveState.canSave) return;
    const form = event.currentTarget;
    const { attachmentIds } = saveState;
    // 제목 입력칸은 값에서 줄바꿈을 지운다. 고치지 않은 제목은 상태에 든 원래 값을 보낸다.
    const input = {
      ...readPostFields(form),
      title,
      ...(post || attachmentIds.length > 0 ? { attachmentIds } : {}),
    };
    submitting.current = true;
    setBusy(true);
    setError("");
    let savedId: string;
    try {
      markSubmitted();
      if (post) {
        const updated = await actions.update(post.id, input);
        savedId = updated.id;
        savedAttachments.current = updated.attachments;
      } else {
        savedId = await actions.create(input);
      }
    } catch (cause) {
      releaseSubmitted();
      let failure = cause;
      let conflict = cause instanceof ApplicationError && "status" in cause && cause.status === 409;
      if (conflict && edit) {
        try {
          if (await edit.checkForHiddenPost() !== "public") return;
        } catch (lookupFailure) {
          failure = lookupFailure;
          conflict = false;
        }
      }
      const errorMessage = conflict
        ? "사진을 다시 올려 주세요."
        : failure instanceof Error ? failure.message : "저장에 실패했어요.";
      let failedDraft: ReturnType<typeof savePostDraft> | undefined;
      if (
        draftKey && accountId &&
        failure instanceof ApplicationError && failure.code === "PET_REQUIRED" &&
        app.isHttpSessionCurrent(accountId, app.sessionGeneration)
      ) {
        const saved = savedAttachments.current;
        const photosChanged = attachmentIds.length !== saved.length ||
          attachmentIds.some((id, index) => id !== saved[index].assetId);
        failedDraft = savePostDraft(draftKey, {
          ...readPostFields(form),
          title,
          error: photosChanged ? `${errorMessage} 사진 변경 사항은 다시 적용해 주세요.` : errorMessage,
        });
      }
      communityFailure(failure, {
        toLogin,
        recheckPet,
        showError: () => {
          const formMounted = mounted.current && form.isConnected;
          const draftToDiscard = postDraftToDiscard(failedDraft, formMounted);
          if (draftKey && draftToDiscard) takePostDraft(draftKey, draftToDiscard);
          if (formMounted) setError(errorMessage);
        },
      });
      return;
    } finally {
      submitting.current = false;
      setBusy(false);
    }
    completeSave();
    if (draftKey) takePostDraft(draftKey);
    // 숨겨 둔 글쓰기 화면에 돌아왔을 때 지난 입력이 남지 않게 한다.
    if (!post) {
      setCategory(listCategory);
      setTitle("");
      setBody("");
      setCategoryOpen(false);
      initialize([]);
    }
    app.notify("이야기를 저장했어요.");
    router.push(`/community/${savedId}`);
  }
  return (
    <form className={styles.editor} onSubmit={save}>
      <header className={styles.toolbar}>
        <h1 className="visually-hidden">{post ? "글 수정" : "글 쓰기"}</h1>
        <div className={styles.toolbarInner}>
          <Link
            className={styles.back}
            href={post ? `/community/${post.id}` : `/community?category=${encodeURIComponent(listCategory)}`}
            aria-label={post ? "게시글 상세로 돌아가기" : `${listCategoryName} 목록으로 돌아가기`}
          >
            <Icon name="arrow" size={20} />
          </Link>
          <button className={styles.submit} type="submit" disabled={!canSubmit} aria-busy={busy}>
            <span>{post ? "저장" : "등록"}</span>
          </button>
        </div>
        {error && (
          <div className={styles.toolbarError}>
            <LifeStatus error={error} />
          </div>
        )}
      </header>
      <div className={styles.fields}>
        <div
          className={styles.category}
          onKeyDown={(event) => {
            if (event.key !== "Escape" || !categoryOpen) return;
            event.preventDefault();
            closeCategories();
          }}
          onBlur={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget)) setCategoryOpen(false);
          }}
        >
          <input type="hidden" name="category" value={category} />
          <button
            ref={categoryTrigger}
            className={styles.categoryButton}
            type="button"
            aria-expanded={categoryOpen}
            aria-controls={categoryOpen ? categoryId : undefined}
            onClick={(event) => {
              event.currentTarget.focus();
              setCategoryOpen(!categoryOpen);
            }}
          >
            <span>카테고리</span>
            <strong>{categoryName}</strong>
            <Icon name="chevron" size={16} />
          </button>
          {categoryOpen && (
            <div className={styles.categoryChoices} id={categoryId} role="group" aria-label="카테고리 선택">
              {categories.map((item) => (
                <button
                  key={item.code}
                  type="button"
                  aria-pressed={category === item.code}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => {
                    setCategory(item.code);
                    closeCategories();
                  }}
                >
                  {item.name}
                  {category === item.code && <Icon name="check" size={17} />}
                </button>
              ))}
            </div>
          )}
        </div>
        <div className={styles.writing}>
          <div className={styles.titleField}>
            <input
              type="text"
              name="title"
              aria-label="제목"
              value={title}
              maxLength={100}
              required
              placeholder="제목을 입력해 주세요"
              onChange={(event) => setTitle(event.target.value)}
              onKeyDown={(event) => {
                if (event.key !== "Enter" || event.nativeEvent.isComposing || event.nativeEvent.keyCode === 229) return;
                event.preventDefault();
                bodyInput.current?.focus();
              }}
            />
          </div>
          <div className={styles.bodyField}>
            <textarea
              ref={bodyInput}
              name="body"
              aria-label="본문"
              aria-describedby={bodyCountId}
              rows={6}
              value={body}
              maxLength={BODY_MAX_LENGTH}
              required
              placeholder="내용을 입력해 주세요"
              onChange={(event) => setBody(event.target.value)}
            />
            <span className={styles.bodyCount} id={bodyCountId}>
              {formatCount.format(body.length)} / {formatCount.format(BODY_MAX_LENGTH)}
            </span>
          </div>
        </div>
        <ServerPostPhotos uploads={uploads} busy={busy} />
        <div className="form-stack">
          {!saveState.canSave && <p className={styles.notice} role="status">{saveState.message}</p>}
        </div>
      </div>
    </form>
  );
}

function ServerPostPhotos({ uploads, busy }: { uploads: ReturnType<typeof usePostPhotos>; busy: boolean }) {
  const picker = useRef<HTMLInputElement>(null);
  const pickDisabled = busy || uploads.photos.length >= MAX_PHOTOS;
  const slides = uploads.photos.map((photo): PhotoSlide => {
    const existing = photo.kind === "existing";
    const slide: PhotoSlide = {
      id: existing ? `existing-${photo.assetId}` : `new-${photo.localId}`,
      src: existing ? photo.thumbnailUrl || photo.contentUrl : uploads.previewUrls.get(photo.localId) ?? "",
      label: existing ? "기존 사진" : photo.file.name,
      remove: () => uploads.remove(photo),
      moveForward: () => uploads.move(photo, "forward"),
      moveBackward: () => uploads.move(photo, "backward"),
    };
    if (existing) return slide;
    if (photo.status === "failed") return { ...slide, status: photo.message, retry: () => void uploads.retry(photo) };
    return { ...slide, status: photo.status === "ready" ? "첨부 준비 완료" : PHOTO_UPLOADING_NOTICE };
  });

  return (
    <section aria-label="글 사진 첨부">
      <RecordActionButton icon="image" disabled={pickDisabled} onClick={() => picker.current?.click()}>
        사진 추가
      </RecordActionButton>
      <input
        ref={picker}
        type="file"
        aria-label="사진 파일 선택"
        accept="image/jpeg,image/png,image/webp"
        multiple
        hidden
        disabled={pickDisabled}
        onChange={({ currentTarget }) => {
          const files = Array.from(currentTarget.files ?? []);
          currentTarget.value = "";
          if (!pickDisabled && files.length > 0) void uploads.add(files);
        }}
      />
      {uploads.notices.map((notice) => <p key={notice} className={styles.notice} role="status">{notice}</p>)}
      {slides.length > 0 && <PhotoAttachmentCarousel photos={slides} disabled={busy} />}
    </section>
  );
}
