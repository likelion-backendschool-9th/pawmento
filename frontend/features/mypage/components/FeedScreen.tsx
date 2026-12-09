"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { isDemoAccount, type Account } from "@/features/member/types/account";
import {
  communityFailure,
  getPostRevision,
  useCommunityPetRecheck,
  useLoginRedirect,
  usePostReactionActions,
  waitForPendingReactions,
} from "@/features/community/hooks/usePosts";
import { decodeFeedHandle, parseFeedHandle, profilePhotoAssetId, type FeedProfileInfo } from "../api/feedApi";
import { cancelUnusedProfilePhotos, profilePhotoIds, uploadProfilePhoto } from "../hooks/uploadProfilePhoto";
import type { FeedPost, ServerFeedPost } from "../types/feed";
import s from "./FeedScreen.module.css";
import { FeedProfileEditor, type FeedAppearance } from "./FeedProfileEditor";
type Tab = "posts" | "likes" | "bookmarks" | "photos";
type TabControl = { tab: Tab; select: (tab: Tab) => void };
const tabs: { id: Tab; label: string; icon: string }[] = [
  { id: "posts", label: "내 글", icon: "book" },
  { id: "photos", label: "앨범", icon: "camera" },
  { id: "likes", label: "좋아요", icon: "heart" },
  { id: "bookmarks", label: "북마크", icon: "bookmark" },
];
export function FeedScreen({ handle }: { handle?: string }) {
  const { account, dependencies, sessionGeneration } = useApp();
  if (!account) return null;
  // 운영 빌드에서는 handle이 인코딩된 채로 온다. 한 번만 풀어 쓴다 (12/9 QA, #1004 회귀)
  if (handle) handle = decodeFeedHandle(handle);
  const own = !handle || handle === `${account.nickname}-${account.tag}`;
  // 내 피드 주소로 들어오면 /me로 보낸다 (#361-S6)
  if (handle && own) return <RedirectToMe />;
  const demo = isDemoAccount(account);
  const key = `${account.id}:${own ? "me" : handle}`;
  // 실제 계정은 서버에서 프로필과 글을 불러온다 (#607, #606)
  if (!demo) {
    const realKey = `${sessionGeneration}:${key}`;
    return handle
      ? <VisitorFeedProfile key={realKey} handle={handle} />
      : <OwnFeedProfile key={realKey} account={account} />;
  }
  const visitor = dependencies.feedPreview.visitor;
  if (!own && handle !== `${visitor.nickname}-${visitor.tag}`)
    return (
      <FeedUnavailable
        title="프로필 연결을 준비하고 있어요"
        body="다른 사람의 피드는 연결 후 확인할 수 있어요."
      />
    );
  const profile = own ? account : visitor;
  return (
    <DemoFeedProfile
      key={key}
      own={own}
      demo={demo}
      nickname={profile.nickname}
      tag={profile.tag ?? "0724"}
      authorId={profile.id}
    />
  );
}

function RedirectToMe() {
  const router = useRouter();
  useEffect(() => {
    router.replace("/me");
  }, [router]);
  return null;
}

function FeedUnavailable({ title, body }: { title: string; body: string }) {
  return (
    <section className={s.unavailable}>
      <Icon name="user" size={32} />
      <h1>{title}</h1>
      <p>{body}</p>
      <Link href="/community">커뮤니티로 돌아가기</Link>
    </section>
  );
}

function OwnFeedProfile({ account }: { account: Account }) {
  const { dependencies } = useApp();
  const requested = useSearchParams().get("tab");
  const tab = requested === "likes" || requested === "bookmarks" || requested === "photos"
    ? requested
    : "posts";
  // 내 피드도 서버의 공개 프로필에서 소개·사진을 받는다 (#1096)
  const [initial, setInitial] = useState<FeedProfileInfo | null | "failed">();
  useEffect(() => {
    let active = true;
    dependencies.feed.profile(account.nickname, account.tag ?? "").then(
      (result) => { if (active) setInitial(result); },
      () => { if (active) setInitial("failed"); },
    );
    return () => {
      active = false;
    };
  }, [dependencies, account.nickname, account.tag]);

  function select(next: Tab) {
    const url = new URL(window.location.href);
    if (next === "posts") url.searchParams.delete("tab");
    else url.searchParams.set("tab", next);
    window.history.replaceState(null, "", url);
  }

  if (initial === undefined) return <LifeStatus loading />;
  // 불러오지 못한 채 저장하면 사진이 지워질 수 있어 화면을 열지 않는다
  if (initial === "failed")
    return <LifeStatus error="피드를 불러오지 못했어요. 잠시 후 다시 시도해 주세요." />;
  return (
    <FeedProfile
      own
      demo={false}
      nickname={account.nickname}
      tag={account.tag ?? ""}
      authorId={account.id}
      tabControl={{ tab, select }}
      initial={initial}
    />
  );
}

// 남의 피드는 주소의 닉네임-태그로 공개 프로필을 찾는다.
// 없는 조합·탈퇴한 회원은 "피드를 찾을 수 없어요"다 (#361-S7)
function VisitorFeedProfile({ handle }: { handle: string }) {
  const { dependencies } = useApp();
  const [profile, setProfile] = useState<FeedProfileInfo | "missing" | "failed" | null>(null);
  useEffect(() => {
    let active = true;
    async function load() {
      const target = parseFeedHandle(handle);
      return target && dependencies.feed.profile(target.nickname, target.tag);
    }
    load().then(
      (result) => {
        if (active) setProfile(result ?? "missing");
      },
      () => {
        if (active) setProfile("failed");
      },
    );
    return () => {
      active = false;
    };
  }, [dependencies, handle]);
  if (profile === null) return <LifeStatus loading />;
  if (profile === "missing")
    return (
      <FeedUnavailable
        title="피드를 찾을 수 없어요"
        body="주소가 바뀌었거나 더 이상 볼 수 없는 피드예요."
      />
    );
  if (profile === "failed")
    return (
      <LifeStatus error="피드를 불러오지 못했어요. 잠시 후 다시 시도해 주세요." />
    );
  return (
    <FeedProfile
      own={false}
      demo={false}
      nickname={profile.nickname}
      tag={profile.tag}
      authorId={profile.memberId}
      initial={profile}
    />
  );
}

type FeedList = "author" | "liked" | "bookmarked";
type ServerFeedPosts =
  | { list: FeedList; kind: "ready"; posts: ServerFeedPost[]; nextCursor: string | null; requestedAt: number }
  | { list: FeedList; kind: "error" };

function useServerFeedPosts(list: FeedList | null, authorId: string, own: boolean) {
  const { account, sessionGeneration, dependencies: { feed } } = useApp();
  const accountId = account?.id;
  const [result, setResult] = useState<ServerFeedPosts>();
  const toLogin = useLoginRedirect();
  const recheckPet = useCommunityPetRecheck();

  useLayoutEffect(() => {
    if (!list) return;
    let active = true;
    async function load(list: FeedList) {
      if (list !== "author") {
        await waitForPendingReactions({ accountId, sessionGeneration }, list === "liked" ? "like" : "bookmark");
      }
      if (!active) return;
      const requestedAt = getPostRevision();
      const page = list === "author"
        ? { posts: await feed.authorPosts(authorId, own), nextCursor: null }
        : await feed.reactionPosts(list, authorId);
      if (active) setResult({ list, kind: "ready", ...page, requestedAt });
    }
    void load(list).catch((cause: unknown) => {
      if (!active) return;
      return communityFailure(cause, {
        toLogin,
        recheckPet,
        showError: () => {
          if (active) setResult({ list, kind: "error" });
        },
      });
    });
    return () => {
      active = false;
      // 탭을 바꾸거나 Next가 화면을 숨기면 돌아올 때 새 목록을 받는다.
      setResult(undefined);
    };
  }, [list, accountId, sessionGeneration, authorId, own, feed, toLogin, recheckPet]);

  return result?.list === list ? result : undefined;
}

function DemoFeedProfile(props: {
  own: boolean;
  demo: boolean;
  nickname: string;
  tag?: string;
  authorId: string;
}) {
  const life = useLife();
  if (!life.state)
    return <LifeStatus loading={!life.error} error={life.error} />;
  return (
    <FeedProfile
      {...props}
      busy={life.busy}
      actionError={life.error}
      onToggle={async (postId, kind) => {
        await life.run(() =>
          life.app.dependencies.life.togglePost(life.actor, postId, kind),
        );
      }}
      posts={life.app.dependencies.feedPreview.list(
        life.state,
        life.actor.id,
        life.actor.name,
        life.app.account?.tag ?? "0724",
      )}
    />
  );
}

function FeedProfile({
  own,
  demo,
  nickname,
  tag,
  authorId,
  initial,
  posts,
  tabControl,
  busy = false,
  actionError,
  onToggle,
}: {
  own: boolean;
  demo: boolean;
  nickname: string;
  tag?: string;
  authorId: string;
  initial?: FeedProfileInfo | null;
  posts?: FeedPost[];
  tabControl?: TabControl;
  busy?: boolean;
  actionError?: string;
  onToggle?: (postId: string, kind: "likes" | "bookmarks") => Promise<void>;
}) {
  const app = useApp();
  const [editing, setEditing] = useState(false);
  // 이번 편집에서 올린 사진 파일과 id. 저장이 실패해 다시 저장할 때 다시 쓴다 (#1096 리뷰)
  const uploadedPhotos = useRef(new Map<File, string>());
  const [appearance, setAppearance] = useState<FeedAppearance>({
    nickname,
    avatar: initial?.avatarUrl ?? "",
    cover: initial?.coverUrl ?? "",
    avatarAssetId: profilePhotoAssetId(initial?.avatarUrl),
    coverAssetId: profilePhotoAssetId(initial?.coverUrl),
    bio: demo
      ? own
        ? "함께한 날들의 작은 발견을 남겨요."
        : "느린 산책과 포근한 오후를 좋아해요."
      : initial?.bio ?? "",
  });
  const shownName = appearance.nickname;
  const [localTab, setLocalTab] = useState<Tab>("posts");
  const tab = tabControl?.tab ?? localTab;
  const setTab = tabControl?.select ?? setLocalTab;
  const [opened, setOpened] = useState<ServerFeedPost | null>(null);
  const uid = useId();
  const available = own ? tabs : [{ ...tabs[0], label: "게시글" }, tabs[1]];
  const reactionList = tab === "likes" ? "liked" : tab === "bookmarks" ? "bookmarked" : null;
  const loaded = useServerFeedPosts(demo ? null : reactionList ?? "author", authorId, own);
  const reactions = usePostReactionActions(app.dependencies.posts);
  const shown = demo ? posts?.filter((post) =>
    tab === "likes"
      ? post.liked
      : tab === "bookmarks"
        ? post.bookmarked
        : post.authorId === authorId &&
          (tab !== "photos" || Boolean(post.photo)),
  ) : loaded?.kind === "ready"
    ? tab === "photos" ? loaded.posts.filter((post) => Boolean(post.photo)) : loaded.posts
    : undefined;
  const requestedAt = loaded?.kind === "ready" ? loaded.requestedAt : undefined;

  function displayAuthor(post: ServerFeedPost, useProfile = true) {
    const ownPost = useProfile && own && post.handle === "me";
    return {
      authorName: ownPost ? shownName : post.author,
      authorTag: ownPost ? tag : post.authorTag,
    };
  }

  return (
    <section
      className={s.feed}
      data-view={tab}
      aria-label={own ? "내 피드" : `${shownName}님의 피드`}
    >
      <div className={s.profileCard}>
        <div className={s.cover} aria-hidden="true">
          {appearance.cover ? (
            <Photo src={appearance.cover} alt="" className={s.coverPhoto} />
          ) : (
            <div className={s.coverArt} />
          )}
        </div>
        <div className={s.profileActions}>
          {own ? (
            <button
              type="button"
              onClick={() => setEditing(true)}
              className={s.edit}
            >
              <Icon name="edit" size={14} />
              프로필 수정
            </button>
          ) : (
            <Link href="/community" className={s.edit}>
              커뮤니티로
            </Link>
          )}
        </div>
        <div className={s.profile}>
          <div className={s.profileTop}>
            <Avatar name={shownName} photo={appearance.avatar} large />
            <div className={s.identity}>
              <h1>{shownName}</h1>
              {tag && <span className={s.tag}>#{tag}</span>}
            </div>
          </div>
          {appearance.bio && <p className={s.bio}>{appearance.bio}</p>}
        </div>
      </div>
      <div className={s.tabs} role="tablist" aria-label="피드 보기">
        {available.map((item, index) => (
          <button
            key={item.id}
            id={`${uid}-${item.id}`}
            role="tab"
            aria-selected={tab === item.id}
            aria-controls={`${uid}-panel`}
            tabIndex={tab === item.id ? 0 : -1}
            onClick={() => setTab(item.id)}
            onKeyDown={(event) => {
              const next =
                event.key === "ArrowRight"
                  ? (index + 1) % available.length
                  : event.key === "ArrowLeft"
                    ? (index + available.length - 1) % available.length
                    : event.key === "Home"
                      ? 0
                      : event.key === "End"
                        ? available.length - 1
                        : null;
              if (next === null) return;
              event.preventDefault();
              setTab(available[next].id);
              document.getElementById(`${uid}-${available[next].id}`)?.focus();
            }}
          >
            <Icon name={item.icon} size={18} />
            <span>{item.label}</span>
          </button>
        ))}
      </div>
      {actionError && <LifeStatus error={actionError} />}
      <div
        role="tabpanel"
        id={`${uid}-panel`}
        aria-labelledby={`${uid}-${tab}`}
        className={s.panel}
        tabIndex={0}
      >
        {shown === undefined ? (
          loaded?.kind === "error"
            ? <LifeStatus error="글을 불러오지 못했어요. 잠시 후 다시 시도해 주세요." />
            : <LifeStatus loading />
        ) : !shown.length ? (
          <div className={s.empty}>
            <Icon name="book" size={28} />
            <h2>아직 모아 둔 이야기가 없어요</h2>
            <p>소중한 순간을 하나씩 채워 보세요.</p>
          </div>
        ) : tab === "photos" ? (
          <div className={s.photos}>
            {shown.map((post) => (
              <button
                key={post.id}
                onClick={() => setOpened(post)}
                aria-label={`${post.title} 사진 보기`}
              >
                <Photo
                  src={post.photo}
                  alt={post.title}
                  className={s.gridPhoto}
                />
              </button>
            ))}
          </div>
        ) : (
          <div>
            {shown.map((post) => {
              const href = post.handle === null ? null
                : post.handle === "me" ? "/me" : `/feed/${encodeURIComponent(post.handle)}`;
              const ownPost = post.handle === "me" && own;
              const { authorName, authorTag } = displayAuthor(post);
              const avatar = <Avatar name={authorName} photo={ownPost ? appearance.avatar : undefined} />;
              const author = (
                <>
                  <span className={s.postAuthorName}>{authorName}</span>
                  {authorTag && <span className={s.postAuthorTag}>#{authorTag}</span>}
                </>
              );
              const reaction = demo ? post : reactions.reactionFor(post, requestedAt);
              const disabled = demo ? busy || !onToggle : reactions.isBusy(post.id);
              return (
                <article className={s.post} key={post.id}>
                  {href ? (
                    <Link href={href} className={s.avatarLink} aria-label={`${demo ? post.author : authorName}님의 피드`}>
                      {avatar}
                    </Link>
                  ) : <span className={s.avatarLink}>{avatar}</span>}
                  <div className={s.postContent}>
                    <div className={s.byline}>
                      {href ? <Link href={href}>{author}</Link> : <span>{author}</span>}
                      <time dateTime={post.date.replaceAll(".", "-")}>
                        {post.date}
                      </time>
                    </div>
                    <Link
                      className={s.postOpen}
                      href={`/community/${encodeURIComponent(post.id)}`}
                    >
                      <h2>{post.title}</h2>
                      <p>{post.body}</p>
                      {post.photo && (
                        <Photo
                          src={post.photo}
                          alt={post.title}
                          className={s.postPhoto}
                        />
                      )}
                    </Link>
                    <div className={s.postMeta}>
                      <button
                        type="button"
                        aria-label={`좋아요 ${reaction.likeCount}개`}
                        aria-pressed={reaction.liked}
                        disabled={disabled}
                        onClick={() => void (demo
                          ? onToggle?.(post.id, "likes")
                          : reactions.toggle(post, "like", { requestedAt }))}
                      >
                        <Icon name="heart" size={17} />
                        {reaction.likeCount}
                      </button>
                      <Link
                        href={`/community/${encodeURIComponent(post.id)}#comments`}
                        aria-label={`댓글 ${post.commentCount}개 보기`}
                      >
                        <Icon name="comment" size={17} />
                        {post.commentCount}
                      </Link>
                      <button
                        type="button"
                        className={s.bookmarkCount}
                        aria-label={`북마크 ${reaction.bookmarkCount}개`}
                        aria-pressed={reaction.bookmarked}
                        disabled={disabled}
                        onClick={() => void (demo
                          ? onToggle?.(post.id, "bookmarks")
                          : reactions.toggle(post, "bookmark", { requestedAt }))}
                      >
                        <Icon name="bookmark" size={17} />
                        {reaction.bookmarkCount}
                      </button>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )}
        {own && !demo && reactionList && loaded?.kind === "ready" && loaded.nextCursor !== null && (
          <p className={s.reactionLimit}>최근 50개까지만 보여요.</p>
        )}
      </div>
      {demo && (
        <p className={s.previewNote}>디자인 미리보기 · 예시 글이에요.</p>
      )}
      {editing && (
        <FeedProfileEditor
          value={appearance}
          demo={demo}
          onClose={() => {
            // 올렸지만 저장하지 못한 사진은 편집을 닫을 때 정리한다 (#1096 리뷰).
            // 프로필은 저장했는데 닉네임만 실패하고 닫으면, 저장한 사진은 정리하지 않는다
            cancelUnusedProfilePhotos(app.dependencies.profileMediaUpload, uploadedPhotos.current,
              [appearance.avatarAssetId ?? null, appearance.coverAssetId ?? null]);
            setEditing(false);
          }}
          onSave={async (next) => {
            const nicknameChanged = next.nickname !== nickname;
            if (demo) {
              if (nicknameChanged) {
                await app.dependencies.auth.update(next.nickname);
                await app.reloadAccount();
              }
              setAppearance(next);
              app.notify("프로필 미리보기를 바꿨어요.");
              return;
            }
            // 새로 고른 사진만 올리고, 바꾸지 않은 사진은 지금 사진 id를 그대로 보낸다 (#1096).
            // 다시 저장할 때는 앞서 올린 사진 id를 다시 쓴다
            const upload = app.dependencies.profileMediaUpload;
            const { avatarAssetId, coverAssetId } = await profilePhotoIds(
              next,
              uploadedPhotos.current,
              (file) => uploadProfilePhoto(upload, file),
            );
            await app.dependencies.feed.updateProfile({ bio: next.bio, avatarAssetId, coverAssetId });
            setAppearance({ ...next, avatarAssetId, coverAssetId, avatarFile: undefined, coverFile: undefined });
            // 사진·소개 저장이 실패했는데 닉네임만 바뀌지 않도록 닉네임은 마지막에 바꾼다 (#1096 리뷰)
            if (nicknameChanged) {
              await app.dependencies.auth.update(next.nickname);
              await app.reloadAccount();
            }
            // 올린 사진 기록은 닉네임까지 바뀐 뒤에 비운다. 닉네임만 실패해 다시 저장하면 같은 사진 id를 다시 쓴다 (#1103 리뷰)
            cancelUnusedProfilePhotos(upload, uploadedPhotos.current, [avatarAssetId, coverAssetId]);
            app.notify("프로필을 수정했어요.");
          }}
        />
      )}
      {opened && (
        <PostPreview
          post={opened}
          {...displayAuthor(opened, !demo)}
          onClose={() => setOpened(null)}
        />
      )}
    </section>
  );
}
function Avatar({
  name,
  photo,
  large = false,
}: {
  name: string;
  photo?: string;
  large?: boolean;
}) {
  return (
    <span
      className={`${s.avatar} ${large ? s.avatarLarge : ""}`}
      aria-hidden="true"
    >
      {photo ? (
        <Photo src={photo} alt="" className={s.avatarPhoto} />
      ) : (
        Array.from(name)[0]
      )}
    </span>
  );
}
function PostPreview({
  post,
  authorName,
  authorTag,
  onClose,
}: {
  post: ServerFeedPost;
  authorName: string;
  authorTag?: string;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    ref.current!.showModal();
  }, []);
  return (
    <dialog
      ref={ref}
      className={s.dialog}
      aria-labelledby={titleId}
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div>
        <header>
          <span>이야기 미리보기</span>
          <button onClick={onClose} aria-label="닫기">
            <Icon name="close" />
          </button>
        </header>
        {post.photo && (
          <Photo src={post.photo} alt={post.title} className={s.detailPhoto} />
        )}
        <h2 id={titleId}>{post.title}</h2>
        <p>{post.body}</p>
        <footer>
          {authorName}
          {authorTag ? `#${authorTag}` : ""} · {post.date}
        </footer>
      </div>
    </dialog>
  );
}
