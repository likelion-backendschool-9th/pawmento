import type { PostAuthor } from "../types/post.ts";

// 글 작성자 표시. 탈퇴한 작성자는 이름 대신 안내를 보여 준다 (#607-S1·S3)
export function authorLabel(author: PostAuthor): string {
  return author ? `${author.nickname}#${author.tag}` : "탈퇴한 회원입니다";
}
