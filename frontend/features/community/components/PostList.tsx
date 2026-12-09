"use client";
import { RecordActionLink } from "@/components/RecordAction";
import Link from "next/link";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { Photo } from "@/components/Photo";
import { AttachmentPhoto } from "@/components/PhotoAttachmentCarousel";
import { Icon } from "@/components/Icon";
import { categories } from "@/features/community/utils/categories";
import { isMine } from "@/features/community/utils/ownership";
import type { Category } from "@/features/community/types/community";
import type { PostApi } from "@/features/community/api/postApi";
import { usePostList } from "@/features/community/hooks/usePosts";
import type { useLife } from "@/features/shell/hooks/useLife";
import {
  LifeStatus,
  LifeEmpty,
  DemoNote,
  lifeStyles as s,
} from "@/features/shell/components/LifeUi";
import { authorLabel } from "../utils/author";
import { findPostListAnchor } from "../utils/postList";
import { clearPostListPosition } from "../hooks/postListHistory";
import listStyles from "./PostList.module.css";
import reactionStyles from "./PostReaction.module.css";
export function PostList({
  life,
  activity = false,
}: {
  life: ReturnType<typeof useLife>;
  activity?: boolean;
}) {
  const router = useRouter();
  const search = useSearchParams();
  const [activityTab, setActivityTab] = useState("posts");
  if (!life.state) return <LifeStatus error={life.error} loading />;
  const requestedCategory = search.get("category");
  const category: Category =
    requestedCategory && Object.hasOwn(categories, requestedCategory)
      ? (requestedCategory as Category)
      : "LIFE";
  const query = search.get("q") ?? "";
  const sort = search.get("sort") ?? "latest";
  const update = (key: string, value: string) => {
    const params = new URLSearchParams(search.toString());
    params.set("category", category);
    if (value) params.set(key, value);
    else params.delete(key);
    router.replace(`${activity ? "/me/activity" : "/community"}?${params}`, {
      scroll: false,
    });
  };
  let posts = life.state.posts.filter(
    (item) =>
      !item.hidden &&
      item.category === category &&
      `${item.title} ${item.body}`.toLowerCase().includes(query.toLowerCase()),
  );
  if (activity)
    posts = posts.filter((item) =>
      activityTab === "bookmarks"
        ? item.bookmarks.includes(life.actor.id)
        : activityTab === "comments"
          ? life.state!.comments.some(
              (comment) =>
                comment.postId === item.id &&
                isMine(comment.authorId, life.actor.id),
            )
          : isMine(item.authorId, life.actor.id),
    );
  posts.sort((a, b) =>
    sort === "popular"
      ? b.likes.length - a.likes.length
      : b.createdAt.localeCompare(a.createdAt),
  );
  return (
    <>
      <CollectionHeading
        title={activity ? "내 커뮤니티 활동" : "커뮤니티"}
        body={<>반려생활의 발견부터 소중한 기억까지,<br />서로의 이야기를 나누어요.</>}
      >
        <RecordActionLink href={`/community/new?category=${category}`}>글 쓰기</RecordActionLink>
      </CollectionHeading>
      <div className={s.communityBanner}>
        <Icon name="users" size={29} />
        <div>
          <strong>함께라서 조금 더 따뜻한 일상</strong>
          <p>나누고 싶은 질문과 경험을 들려주세요.</p>
        </div>
        <Link
          href={activity ? "/community" : "/me/activity"}
          className="text-link"
        >
          {activity ? "커뮤니티로" : "내가 쓴 글 · 댓글 · 북마크"}
          <Icon name="arrow" size={16} />
        </Link>
      </div>
      {activity && (
        <div className={s.tabs}>
          {[
            ["posts", "내가 쓴 글"],
            ["comments", "내 댓글"],
            ["bookmarks", "북마크"],
          ].map(([key, label]) => (
            <button
              key={key}
              className={activityTab === key ? s.selected : ""}
              onClick={() => setActivityTab(key)}
            >
              {label}
            </button>
          ))}
        </div>
      )}
      <nav className={s.categories} aria-label="커뮤니티 카테고리">
        {Object.entries(categories).map(([key, label]) => (
          <button
            key={key}
            className={category === key ? s.selected : ""}
            aria-pressed={category === key}
            onClick={() => update("category", key)}
          >
            {label}
          </button>
        ))}
      </nav>
      <div className={s.toolbar}>
        <form
          onSubmit={(event) => {
            event.preventDefault();
            update(
              "q",
              String(new FormData(event.currentTarget).get("q") ?? ""),
            );
          }}
          className={s.search}
        >
          <Icon name="search" size={18} />
          <input
            key={query}
            name="q"
            defaultValue={query}
            placeholder="제목이나 내용을 검색해 보세요"
            aria-label="게시글 검색"
          />
          <button type="submit">검색</button>
        </form>
        <label className="visually-hidden" htmlFor="post-sort">
          정렬
        </label>
        <select
          id="post-sort"
          value={sort}
          onChange={(event) => update("sort", event.target.value)}
        >
          <option value="latest">최신순</option>
          <option value="popular">인기순</option>
        </select>
      </div>
      {["FUNERAL", "MEMORIAL"].includes(category) && (
        <DemoNote>
          개인 경험을 나누는 공간입니다. 장례·건강 관련 전문적인 판단은 해당
          전문가에게 확인해 주세요.
        </DemoNote>
      )}
      <div className={s.postList}>
        {posts.map((post) => (
          <Link
            href={`/community/${post.id}`}
            key={post.id}
            className={s.postCard}
          >
            {post.photoUrl && (
              <Photo
                src={post.photoUrl}
                alt={post.title}
                className={s.postPhoto}
              />
            )}
            <div>
              <span className="badge">{categories[post.category]}</span>
              <h2>{post.title}</h2>
              <p>{post.body}</p>
              <footer>
                <span>
                  {post.author} ·{" "}
                  {new Date(post.createdAt).toLocaleDateString("ko-KR")}
                </span>
                <span>
                  <Icon name="heart" size={16} />
                  {post.likes.length}
                  <Icon name="comment" size={16} />
                  {
                    life.state!.comments.filter(
                      (comment) => comment.postId === post.id,
                    ).length
                  }
                </span>
              </footer>
            </div>
          </Link>
        ))}
      </div>
      {!posts.length && (
        <LifeEmpty
          title="아직 이야기가 없어요"
          body="첫 번째 이야기를 나누어 주세요."
          href={`/community/new?category=${category}`}
          action="글 쓰기"
          actionIcon="edit"
        />
      )}
      <DemoNote>
        게시글과 댓글은 이 브라우저에서만 공유되는 데모 데이터입니다. 실제
        사용자에게 공개되지 않아요.
      </DemoNote>
    </>
  );
}

// 가입·로그인한 회원의 목록은 서버의 카테고리와 커서를 사용한다.
export function ServerPostList({ posts: api }: { posts: PostApi }) {
  const router = useRouter();
  const search = useSearchParams();
  const list = usePostList(api, search.get("category"));
  const { category, loaded, canLoadMore, loadMore, position } = list;
  const scrollArea = useRef<HTMLDivElement>(null);
  const sentinel = useRef<HTMLDivElement>(null);
  const cursor = loaded?.nextCursor;
  const writeHref = category
    ? `/community/new?category=${encodeURIComponent(category)}`
    : "/community/new";

  useLayoutEffect(() => {
    const area = scrollArea.current;
    if (!area) return;
    area.scrollTop = 0;
    return () => {
      area.style.paddingBlockStart = "";
      area.style.paddingBlockEnd = "";
    };
  }, [category]);

  useLayoutEffect(() => {
    const area = scrollArea.current;
    if (!position || !loaded || !area) return;
    const anchorId = findPostListAnchor(position, loaded.posts);
    const anchor = anchorId && area.querySelector(`[data-post-id="${CSS.escape(anchorId)}"]`);
    if (anchor) {
      const bounds = area.getBoundingClientRect();
      const offset = anchor.getBoundingClientRect().top - bounds.top - position.offset;
      const top = area.scrollTop + offset;
      // 삭제 후 스크롤 범위가 줄어도 기준 글의 화면 내 위치를 맞춘다.
      const contentBottom = area.lastElementChild?.getBoundingClientRect().bottom ?? bounds.bottom;
      const end = offset + bounds.bottom - contentBottom;
      if (top < 0) area.style.paddingBlockStart = `${-top}px`;
      if (top > 0 && end > 0) area.style.paddingBlockEnd = `${Math.ceil(end)}px`;
      area.scrollTop = Math.max(0, top);
    } else {
      area.scrollTop = 0;
    }
  }, [position, loaded]);

  useEffect(() => {
    if (!canLoadMore || !scrollArea.current || !sentinel.current) return;
    let active = true;
    const observer = new IntersectionObserver(([entry]) => {
      if (active && entry.isIntersecting) loadMore();
    }, { root: scrollArea.current, rootMargin: "0px 0px 72px" });
    observer.observe(sentinel.current);
    return () => {
      active = false;
      observer.disconnect();
    };
  }, [category, canLoadMore, cursor, loadMore]);

  return (
    <section className={listStyles.board} aria-label="커뮤니티">
      <CollectionHeading title="커뮤니티">
        <RecordActionLink href={writeHref} compact>글 쓰기</RecordActionLink>
      </CollectionHeading>
      {list.categories && (
        <nav className={listStyles.categories} aria-label="커뮤니티 카테고리">
          {list.categories.map((item) => (
            <button
              key={item.code}
              type="button"
              aria-pressed={category === item.code}
              onClick={() => {
                if (item.code === category) return;
                clearPostListPosition();
                router.replace(`/community?category=${encodeURIComponent(item.code)}`, { scroll: false });
              }}
            >
              {item.name}
            </button>
          ))}
        </nav>
      )}
      <div ref={scrollArea} className={listStyles.listArea} tabIndex={0} role="region" aria-label="게시글 목록">
        {category && ["FUNERAL", "MEMORIAL"].includes(category) && (
          <DemoNote>
            개인 경험을 나누는 공간입니다. 장례·건강 관련 전문적인 판단은 해당
            전문가에게 확인해 주세요.
          </DemoNote>
        )}
        {loaded?.posts.length ? (
          <ol className={listStyles.posts}>
            {loaded.posts.map((post) => (
              <li key={post.id}>
                <Link
                  href={`/community/${post.id}`}
                  className={listStyles.post}
                  data-post-id={post.id}
                  onNavigate={() => {
                    const area = scrollArea.current;
                    const anchor = area?.querySelector(`[data-post-id="${CSS.escape(post.id)}"]`);
                    if (!anchor || !area) return;
                    list.savePosition({
                      ids: loaded.posts.map(({ id }) => id),
                      anchorId: post.id,
                      offset: anchor.getBoundingClientRect().top - area.getBoundingClientRect().top,
                      pageCount: loaded.pageCount,
                    });
                  }}
                >
                  <div>
                    <h2 className={listStyles.postTitle}>{post.title}</h2>
                    {!post.hidden && <p className={listStyles.excerpt}>{post.preview}</p>}
                  </div>
                  {post.thumbnailUrl && (
                    <AttachmentPhoto src={post.thumbnailUrl} alt="" className={listStyles.photo} />
                  )}
                  <footer className={listStyles.meta}>
                    <span className={listStyles.author}>
                      <span title={authorLabel(post.author)}>{authorLabel(post.author)}</span>
                      <time dateTime={post.createdAt}>{new Date(post.createdAt).toLocaleDateString("ko-KR")}</time>
                    </span>
                    {!post.hidden && (
                      <span className={`${reactionStyles.counts} ${listStyles.counts}`}>
                        <span className={reactionStyles.count} data-liked={post.liked}>
                          <Icon name="heart" size={14} />
                          <span className="visually-hidden">좋아요{post.liked ? " (내가 누름)" : ""}{" "}</span>
                          {post.likeCount}
                        </span>
                        <span className={reactionStyles.count}>
                          <Icon name="commentBox" size={14} />
                          <span className="visually-hidden">댓글 </span>
                          {post.commentCount}
                        </span>
                        {post.viewCount !== undefined && (
                          <span className={reactionStyles.count}>
                            <Icon name="eye" size={14} />
                            <span className="visually-hidden">조회수 </span>
                            {post.viewCount}
                          </span>
                        )}
                      </span>
                    )}
                  </footer>
                </Link>
              </li>
            ))}
          </ol>
        ) : loaded && !cursor ? (
          <LifeEmpty
            title="아직 이야기가 없어요"
            body="첫 번째 이야기를 나누어 주세요."
            href={writeHref}
            action="글 쓰기"
            actionIcon="edit"
          />
        ) : null}
        {list.error || list.moreError ? (
          <div className={listStyles.status}>
            <LifeStatus error={list.error || list.moreError} />
            <button className="button secondary" type="button" onClick={list.retry}>다시 시도</button>
          </div>
        ) : (!loaded || list.loadingMore) && <LifeStatus loading />}
        {canLoadMore && <div ref={sentinel} className={listStyles.sentinel} aria-hidden="true" />}
      </div>
    </section>
  );
}
