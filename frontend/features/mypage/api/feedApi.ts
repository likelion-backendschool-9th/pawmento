import { registrationDate } from "../../../lib/date.ts";
import { toId, toNullableId } from "../../community/api/responseId.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { ServerFeedPost } from "../types/feed.ts";

type ProfileDto = { memberId: number; nickname: string; tag: string; bio?: unknown; avatarUrl?: unknown; coverUrl?: unknown };

type FeedPostDto = {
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
  bookmarkCount: number | null;
  bookmarked: boolean | null;
  hidden?: boolean;
};

export type FeedProfileInfo = {
  memberId: string; nickname: string; tag: string;
  bio: string; avatarUrl: string | null; coverUrl: string | null;
};

// 서버가 준 피드 프로필 사진 주소만 쓴다. 다른 값이면 사진이 없는 것으로 본다 (#1096)
function profilePhotoUrl(value: unknown): string | null {
  return typeof value === "string" && /^\/api\/v1\/members\/[1-9]\d*\/profile-photos\/(avatar|cover)\?v=[1-9]\d*$/.test(value)
    ? value
    : null;
}

// 사진 주소 끝의 v가 사진 id다. 사진을 바꾸지 않고 저장할 때 지금 사진을 그대로 보낸다 (#1096)
export function profilePhotoAssetId(url: string | null | undefined): string | null {
  const match = url ? /[?&]v=([1-9]\d*)$/.exec(url) : null;
  return match ? match[1] : null;
}

// 피드 주소의 handle을 한 번만 푼다. 운영 빌드의 Next.js는 [handle]을 인코딩된 채(%EA%B9%80…)로 넘긴다.
// 링크는 닉네임의 %도 %25로 인코딩하므로 한 번만 풀면 닉네임 속 '%20' 같은 글자도 그대로 남는다.
// 깨진 % 표기 주소는 Next.js가 경로를 맞출 때 먼저 400으로 거절해 여기까지 오지 않는다. 직접 넘겨도 예외 대신 받은 값을 돌려준다 (12/9 QA, #1066 리뷰)
export function decodeFeedHandle(raw: string): string {
  try {
    return decodeURIComponent(raw);
  } catch {
    return raw;
  }
}

// 피드 주소의 handle(닉네임-태그). 닉네임에 '-'가 있을 수 있어 마지막 '-' 뒤 숫자 4자리를 태그로 본다 (#361-S6)
export function parseFeedHandle(handle: string): { nickname: string; tag: string } | null {
  const match = /^(.+)-(\d{4})$/.exec(handle);
  return match ? { nickname: match[1], tag: match[2] } : null;
}

export function feedHandle(nickname: string, tag: string): string {
  return `${nickname}-${tag}`;
}

function toFeedPost(dto: FeedPostDto, memberId?: string): ServerFeedPost {
  const authorId = toNullableId(dto.authorId, "작성자 id");
  const nickname = dto.authorNickname ?? "";
  const tag = dto.authorTag ?? "";
  return {
    // 반올림된 Long id로 다른 글·작성자를 열지 않게 안전한 정수만 쓴다 (#990 리뷰)
    id: toId(dto.postId, "글 id"),
    authorId,
    author: authorId === null ? "탈퇴한 회원입니다" : nickname,
    authorTag: authorId === null ? undefined : tag || undefined,
    likeCount: dto.likeCount ?? 0,
    commentCount: dto.commentCount ?? 0,
    bookmarkCount: dto.bookmarkCount ?? 0,
    handle: authorId === null ? null : authorId === memberId ? "me" : feedHandle(nickname, tag),
    title: dto.title,
    body: dto.preview ?? "",
    photo: dto.thumbnailUrl ?? "",
    // 한국 날짜로 보여 준다(서버 시각은 UTC)
    date: registrationDate(dto.createdAt).replaceAll("-", "."),
    liked: dto.liked === true,
    bookmarked: dto.bookmarked === true,
  };
}

// 피드 화면이 쓰는 서버 API (#607, #606)
export function createFeedApi(http: ApiClient) {
  async function firstPage(path: string, memberId?: string) {
    const page = await http.get<{ posts: FeedPostDto[]; nextCursor: number | null }>(path);
    return {
      posts: page.posts.filter((post) => !post.hidden).map((post) => toFeedPost(post, memberId)),
      nextCursor: page.nextCursor,
    };
  }

  return {
    // 없거나 탈퇴 대기 회원이면 서버가 404다. 화면은 "피드를 찾을 수 없어요"로 보여 준다 (#361-S7)
    async profile(nickname: string, tag: string): Promise<FeedProfileInfo | null> {
      try {
        const dto = await http.get<ProfileDto>(`/members/profile?${new URLSearchParams({ nickname, tag })}`);
        return {
          memberId: toId(dto.memberId, "회원 id"), nickname: dto.nickname, tag: dto.tag,
          bio: typeof dto.bio === "string" ? dto.bio : "",
          avatarUrl: profilePhotoUrl(dto.avatarUrl),
          coverUrl: profilePhotoUrl(dto.coverUrl),
        };
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 404) return null;
        throw cause;
      }
    },
    // 작성자별 글 첫 페이지(최신순, 최대 50개). 숨겨진 글은 피드에 보이지 않는다 (#361-S3)
    async authorPosts(authorId: string, own: boolean) {
      const { posts } = await firstPage(`/posts?${new URLSearchParams({ authorId, size: "50" })}`, own ? authorId : undefined);
      return posts;
    },
    async reactionPosts(reaction: "liked" | "bookmarked", memberId: string) {
      const { posts, nextCursor } = await firstPage(`/posts/${reaction}?size=50`, memberId);
      return { posts, nextCursor: toNullableId(nextCursor, "커서") };
    },
    // 소개와 사진 id를 한 번에 저장한다. 사진을 지우려면 null이다 (#1096)
    async updateProfile(input: { bio: string; avatarAssetId: string | null; coverAssetId: string | null }) {
      await http.patch("/members/me/profile", {
        bio: input.bio,
        avatarAssetId: input.avatarAssetId === null ? null : Number(input.avatarAssetId),
        coverAssetId: input.coverAssetId === null ? null : Number(input.coverAssetId),
      });
    },
  };
}
