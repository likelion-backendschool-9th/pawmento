"use client";
import Link from "next/link";
import { PostList } from "@/features/community/components/PostList";
import type { useLife } from "@/features/shell/hooks/useLife";
import { LifeEmpty, lifeStyles } from "@/features/shell/components/LifeUi";
export function ActivityView({ life }: { life: ReturnType<typeof useLife> }) {
  return <PostList life={life} activity />;
}

// 실제 계정은 내 피드에서 글과 반응을 모아 본다. 내가 쓴 댓글 목록은 준비 중이다.
export function ServerActivityNotice() {
  return (
    <>
      <LifeEmpty
        title="내 커뮤니티 활동"
        body="내가 쓴 글은 내 피드에서 볼 수 있어요. 내가 쓴 댓글을 모아 보는 기능은 준비 중이에요."
        href="/community"
        action="커뮤니티로"
      />
      <nav className={lifeStyles.inlineActions} aria-label="내 피드 반응 목록">
        <Link className="button secondary" href="/me?tab=likes">좋아요한 글</Link>
        <Link className="button secondary" href="/me?tab=bookmarks">북마크한 글</Link>
      </nav>
    </>
  );
}
