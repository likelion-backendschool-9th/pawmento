"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { isDemoAccount, type Account } from "@/features/member/types/account";
import { parseFeedHandle, type FeedProfileInfo } from "../api/feedApi";
import type { FeedPost } from "../types/feed";
import s from "./FeedScreen.module.css";
import { FeedProfileEditor, type FeedAppearance } from "./FeedProfileEditor";
type Tab = "posts" | "likes" | "bookmarks" | "photos";
const tabs: { id: Tab; label: string; icon: string }[] = [
  { id: "posts", label: "내 글", icon: "book" },
  { id: "photos", label: "앨범", icon: "camera" },
  { id: "likes", label: "좋아요", icon: "heart" },
  { id: "bookmarks", label: "북마크", icon: "bookmark" },
];
export function FeedScreen({ handle }: { handle?: string }) {
  const { account, dependencies } = useApp();
  if (!account) return null;
  try {
    if (handle) handle = decodeURIComponent(handle);
  } catch {
    /* 잘못된 경로는 준비 화면으로 처리한다. */
  }
  const own = !handle || handle === `${account.nickname}-${account.tag}`;
    // 내 피드 주소로 들어오면 /me로 보낸다 (#361-S6)
  if (handle && own) return <RedirectToMe />;
  const demo = isDemoAccount(account);
  const key = `${account.id}:${own ? "me" : handle}`;
  // 실제 계정은 서버에서 프로필과 글을 불러온다 (#607, #606)
  if (!demo)
    return (
      <RealFeedProfile
        key={key}
        account={account}
        handle={own ? undefined : handle}
      />
    );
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

type RealFeed = { profile: FeedProfileInfo; posts: FeedPost[] };

// 내 피드는 내 계정으로, 남의 피드는 주소의 닉네임-태그로 공개 프로필을 찾아 글을 불러온다.
// 없는 조합·탈퇴한 회원은 "피드를 찾을 수 없어요"다 (#361-S7)
function RealFeedProfile({
  account,
  handle,
}: {
  account: Account;
  handle?: string;
}) {
  const { dependencies } = useApp();
  const [feed, setFeed] = useState<RealFeed | "missing" | "failed" | null>(
    null,
  );
  useEffect(() => {
    let active = true;
    async function load(): Promise<RealFeed | "missing"> {
      if (!handle) {
        const profile = {
          memberId: account.id,
          nickname: account.nickname,
          tag: account.tag ?? "",
        };
        return {
          profile,
          posts: await dependencies.feed.authorPosts(account.id, true),
        };
      }
      const target = parseFeedHandle(handle);
      const profile =
        target && (await dependencies.feed.profile(target.nickname, target.tag));
      if (!profile) return "missing";
      return {
        profile,
        posts: await dependencies.feed.authorPosts(profile.memberId, false),
      };
    }
    load().then(
      (result) => {
        if (active) setFeed(result);
      },
      () => {
        if (active) setFeed("failed");
      },
    );
    return () => {
      active = false;
    };
  }, [account, dependencies, handle]);
  if (feed === null) return <LifeStatus loading />;
  if (feed === "missing")
    return (
      <FeedUnavailable
        title="피드를 찾을 수 없어요"
        body="주소가 바뀌었거나 더 이상 볼 수 없는 피드예요."
      />
    );
  if (feed === "failed")
    return (
      <LifeStatus error="피드를 불러오지 못했어요. 잠시 후 다시 시도해 주세요." />
    );
  return (
    <FeedProfile
      own={!handle}
      demo={false}
      nickname={feed.profile.nickname}
      tag={feed.profile.tag}
      authorId={feed.profile.memberId}
      posts={feed.posts}
    />
  );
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
  posts,
  busy = false,
  actionError,
  onToggle,
}: {
  own: boolean;
  demo: boolean;
  nickname: string;
  tag?: string;
  authorId: string;
  posts: FeedPost[] | null;
  busy?: boolean;
  actionError?: string;
  onToggle?: (postId: string, kind: "likes" | "bookmarks") => Promise<void>;
}) {
  const app = useApp();
  const [editing, setEditing] = useState(false);
  const [appearance, setAppearance] = useState<FeedAppearance>({
    nickname,
    avatar: "",
    cover: "",
    bio: demo
      ? own
        ? "함께한 날들의 작은 발견을 남겨요."
        : "느린 산책과 포근한 오후를 좋아해요."
      : "",
  });
  const shownName = appearance.nickname;
  const [tab, setTab] = useState<Tab>("posts");
  const [opened, setOpened] = useState<FeedPost | null>(null);
  const uid = useId();
  const available = own ? tabs : [{ ...tabs[0], label: "게시글" }, tabs[1]];
  // 실제 계정의 좋아요·북마크는 #364가 연결하기 전까지 준비 중으로 보인다
  const shown =
    !demo && (tab === "likes" || tab === "bookmarks")
      ? undefined
      : posts?.filter((post) =>
    tab === "likes"
      ? post.liked
      : tab === "bookmarks"
        ? post.bookmarked
        : post.authorId === authorId &&
          (tab !== "photos" || Boolean(post.photo)),
  );
  const href = (post: FeedPost) =>
    post.handle === "me" ? "/me" : `/feed/${encodeURIComponent(post.handle)}`;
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
          <div className={s.empty}>
            <Icon name={tabs.find((item) => item.id === tab)!.icon} size={28} />
            <h2>
              {available.find((item) => item.id === tab)!.label} 연결을 준비하고
              있어요
            </h2>
            <p>연결이 완료되면 이곳에서 모아 볼 수 있어요.</p>
          </div>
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
            {shown.map((post) => (
              <article className={s.post} key={post.id}>
                <Link
                  href={href(post)}
                  className={s.avatarLink}
                  aria-label={`${post.author}님의 피드`}
                >
                  <Avatar
                    name={post.handle === "me" && own ? shownName : post.author}
                    photo={
                      post.handle === "me" && own
                        ? appearance.avatar
                        : undefined
                    }
                  />
                </Link>
                <div className={s.postContent}>
                  <div className={s.byline}>
                    <Link href={href(post)}>
                      <span className={s.postAuthorName}>
                        {post.handle === "me" && own ? shownName : post.author}
                      </span>
                      {(post.handle === "me" && own ? tag : post.authorTag) && (
                        <span className={s.postAuthorTag}>
                          #{post.handle === "me" && own ? tag : post.authorTag}
                        </span>
                      )}
                    </Link>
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
                      aria-label={`좋아요 ${post.likeCount}개`}
                      aria-pressed={post.liked}
                      disabled={busy || !onToggle}
                      onClick={() => void onToggle?.(post.id, "likes")}
                    >
                      <Icon name="heart" size={17} />
                      {post.likeCount}
                    </button>
                    <Link
                      href={`/community/${encodeURIComponent(post.id)}#comments`}
                      aria-label={`댓글 ${post.commentCount}개 보기`}
                    >
                      <Icon name="comment" size={17} />
                      {post.commentCount}
                    </Link>
                    {/* 실제 계정의 북마크 수는 #364 연결 전까지 숨긴다 (#992 리뷰) */}
                    {demo && (
                    <button
                      type="button"
                      className={s.bookmarkCount}
                      aria-label={`북마크 ${post.bookmarkCount}개`}
                      aria-pressed={post.bookmarked}
                      disabled={busy || !onToggle}
                      onClick={() => void onToggle?.(post.id, "bookmarks")}
                    >
                      <Icon name="bookmark" size={17} />
                      {post.bookmarkCount}
                    </button>
                    )}
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </div>
      {demo && (
        <p className={s.previewNote}>디자인 미리보기 · 예시 글이에요.</p>
      )}
      {editing && (
        <FeedProfileEditor
          value={appearance}
          demo={demo}
          onClose={() => setEditing(false)}
          onSave={async (next) => {
            if (next.nickname !== nickname) {
              await app.dependencies.auth.update(next.nickname);
              await app.reloadAccount();
            }
            setAppearance(next);
            app.notify(
              demo ? "프로필 미리보기를 바꿨어요." : "프로필을 수정했어요.",
            );
          }}
        />
      )}
      {opened && <PostPreview post={opened} onClose={() => setOpened(null)} />}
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
  onClose,
}: {
  post: FeedPost;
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
          {post.author}
          {post.authorTag ? `#${post.authorTag}` : ""} · {post.date}
        </footer>
      </div>
    </dialog>
  );
}
