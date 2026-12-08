import { registrationDate } from "../../../lib/date.ts";
import { toId } from "../../community/api/responseId.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { FeedPost } from "../types/feed.ts";

type ProfileDto = { memberId: number; nickname: string; tag: string };

type AuthorPostDto = {
  postId: number;
  title: string;
  preview: string | null;
  authorId: number | null;
  authorNickname?: string | null;
  authorTag?: string | null;
  createdAt: string;
  thumbnailUrl: string | null;
  commentCount: number | null;
  likeCount: number | null;
  liked: boolean | null;
  hidden?: boolean;
};

export type FeedProfileInfo = { memberId: string; nickname: string; tag: string };

// 피드 주소의 handle(닉네임-태그). 닉네임에 '-'가 있을 수 있어 마지막 '-' 뒤 숫자 4자리를 태그로 본다 (#361-S6)
export function parseFeedHandle(handle: string): { nickname: string; tag: string } | null {
  const match = /^(.+)-(\d{4})$/.exec(handle);
  return match ? { nickname: match[1], tag: match[2] } : null;
}

export function feedHandle(nickname: string, tag: string): string {
  return `${nickname}-${tag}`;
}

// 작성자별 글을 피드 카드 모양으로 바꾼다. 좋아요 수는 서버 값을 쓰고, 북마크는 #364가 연결하기 전까지 카드에서 숨긴다
function toFeedPost(dto: AuthorPostDto, own: boolean): FeedPost {
  const nickname = dto.authorNickname ?? "";
  const tag = dto.authorTag ?? "";
  return {
    // 반올림된 Long id로 다른 글·작성자를 열지 않게 안전한 정수만 쓴다 (#990 리뷰)
    id: toId(dto.postId, "글 id"),
    authorId: toId(dto.authorId, "작성자 id"),
    author: nickname,
    authorTag: tag || undefined,
    likeCount: dto.likeCount ?? 0,
    commentCount: dto.commentCount ?? 0,
    bookmarkCount: 0,
    handle: own ? "me" : feedHandle(nickname, tag),
    title: dto.title,
    body: dto.preview ?? "",
    photo: dto.thumbnailUrl ?? "",
    // 한국 날짜로 보여 준다(서버 시각은 UTC)
    date: registrationDate(dto.createdAt).replaceAll("-", "."),
    liked: dto.liked === true,
    bookmarked: false,
  };
}

// 피드 화면이 쓰는 서버 API (#607, #606)
export function createFeedApi(http: ApiClient) {
  return {
    // 없거나 탈퇴 대기 회원이면 서버가 404다. 화면은 "피드를 찾을 수 없어요"로 보여 준다 (#361-S7)
    async profile(nickname: string, tag: string): Promise<FeedProfileInfo | null> {
      try {
        const dto = await http.get<ProfileDto>(`/members/profile?${new URLSearchParams({ nickname, tag })}`);
        return { memberId: toId(dto.memberId, "회원 id"), nickname: dto.nickname, tag: dto.tag };
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 404) return null;
        throw cause;
      }
    },
    // 작성자별 글 첫 페이지(최신순, 최대 50개). 숨겨진 글은 피드에 보이지 않는다 (#361-S3)
    async authorPosts(authorId: string, own: boolean): Promise<FeedPost[]> {
      const page = await http.get<{ posts: AuthorPostDto[] }>(`/posts?${new URLSearchParams({ authorId, size: "50" })}`);
      return page.posts.filter((post) => !post.hidden).map((post) => toFeedPost(post, own));
    },
  };
}
