import type { PostAuthor } from "../types/post.ts";

// 글 작성자 표시. 탈퇴한 작성자는 이름 대신 안내를 보여 준다 (#607-S1·S3)
export function authorLabel(author: PostAuthor): string {
  return author ? `${author.nickname}#${author.tag}` : "탈퇴한 회원입니다";
}

// 작성자를 누르면 갈 피드 주소. 내 글은 /me, 탈퇴한 작성자는 링크가 없다(null) (#361-S6)
export function authorFeedHref(author: PostAuthor, mine: boolean): string | null {
  if (!author) return null;
  if (mine) return "/me";
  return `/feed/${encodeURIComponent(`${author.nickname}-${author.tag}`)}`;
}
