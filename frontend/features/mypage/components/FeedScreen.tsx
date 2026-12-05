"use client";
import Link from "next/link";
import { useEffect, useId, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { isDemoAccount } from "@/features/member/types/account";
import {
  demoFeedPosts,
  demoFeedVisitor,
  type FeedPost,
} from "@/mocks/demoFeed";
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
  const { account } = useApp();
  if (!account) return null;
  try {
    if (handle) handle = decodeURIComponent(handle);
  } catch {
    /* 잘못된 경로는 준비 화면으로 처리한다. */
  }
  const own = !handle || handle === `${account.nickname}-${account.tag}`;
  const demo = isDemoAccount(account);
  if (!own && !(demo && handle === "코코네-0412"))
    return (
      <section className={s.unavailable}>
        <Icon name="user" size={32} />
        <h1>프로필 연결을 준비하고 있어요</h1>
        <p>다른 사람의 피드는 연결 후 확인할 수 있어요.</p>
        <Link href="/community">커뮤니티로 돌아가기</Link>
      </section>
    );
  const profile = own ? account : demoFeedVisitor;
  return (
    <FeedProfile
      key={`${account.id}:${own ? "me" : handle}`}
      own={own}
      demo={demo}
      nickname={profile.nickname}
      tag={profile.tag ?? (demo ? "0724" : undefined)}
      authorId={profile.id}
      posts={demo ? demoFeedPosts(account.id, account.nickname) : null}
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
}: {
  own: boolean;
  demo: boolean;
  nickname: string;
  tag?: string;
  authorId: string;
  posts: FeedPost[] | null;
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
  const authored = posts?.filter((post) => post.authorId === authorId);
  const shown = posts?.filter((post) =>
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
      aria-label={own ? "내 피드" : `${shownName}님의 피드`}
    >
      <div className={s.profileCard}>
        <div className={s.cover} aria-hidden="true">
          {appearance.cover ? (
            <Photo src={appearance.cover} alt="" className={s.coverPhoto} />
          ) : (
            <>
              <div className={s.coverArt}>
                <Icon name="leaf" size={45} />
                <span />
                <span />
              </div>
              <p>차곡차곡, 우리의 이야기</p>
            </>
          )}
        </div>
        <div className={s.profile}>
          <div className={s.profileTop}>
            <Avatar name={shownName} photo={appearance.avatar} large />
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
          <div className={s.identity}>
            <h1>{shownName}</h1>
            {tag && <span className={s.tag}>#{tag}</span>}
          </div>
          {appearance.bio && <p className={s.bio}>{appearance.bio}</p>}
          <div className={s.meta}>
            {authored ? (
              <span>
                <Icon name="book" size={14} />
                <strong>{authored.length}</strong>개의 이야기
              </span>
            ) : (
              <span>나의 이야기가 모이는 곳</span>
            )}
            {demo && <span className={s.demo}>디자인 미리보기</span>}
          </div>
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
                      {post.handle === "me" && own ? shownName : post.author}
                    </Link>
                    <time dateTime={post.date.replaceAll(".", "-")}>
                      {post.date.slice(5)}
                    </time>
                  </div>
                  <button
                    className={s.postOpen}
                    onClick={() => setOpened(post)}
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
                  </button>
                  <div className={s.postMeta}>
                    <span>
                      <Icon name="heart" size={16} />
                      {post.liked ? "좋아한 이야기" : "소중한 일상"}
                    </span>
                    {post.bookmarked && <Icon name="bookmark" size={16} />}
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </div>
      {demo && (
        <p className={s.previewNote}>피드 디자인을 위한 예시 글이에요.</p>
      )}
      {editing && (
        <FeedProfileEditor
          value={appearance}
          tag={tag}
          demo={demo}
          onClose={() => setEditing(false)}
          onSave={async (next) => {
            if (!demo && next.nickname !== nickname) {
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
          {post.author} · {post.date}
        </footer>
      </div>
    </dialog>
  );
}
