import type { JsonDeleteApiClient } from "../../../lib/http/apiClient.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type {
  PostAuthor,
  PostAttachment,
  PostBookmark,
  PostCategory,
  PostDetail,
  PostInput,
  PostLike,
  PostPage,
  PostSummary,
} from "../types/post.ts";
import { toId, toNullableId } from "./responseId.ts";

const PAGE_SIZE = 20;

type PostReactionsDto = { [Field in keyof (PostLike & PostBookmark)]: unknown };
const hiddenReactions = { liked: null, likeCount: null, bookmarked: null, bookmarkCount: null };

type PostSummaryDto = PostReactionsDto & {
  postId: number;
  category: string;
  categoryName: string;
  title: string;
  preview: string | null;
  authorId: number | null;
  createdAt: string;
  thumbnailUrl: unknown;
  commentCount: unknown;
  viewCount?: unknown;
  hidden?: boolean;
  authorNickname?: string | null;
  authorTag?: string | null;
};

type PostDto = PostReactionsDto & {
  postId: number;
  category: string;
  categoryName: string;
  title: string;
  body: string | null;
  authorId: number | null;
  createdAt: string;
  updatedAt: string;
  attachments: unknown;
  commentCount: unknown;
  viewCount: unknown;
  authorAvatarUrl: unknown;
  hidden?: boolean;
  hiddenNotice?: unknown;
  authorNickname?: string | null;
  authorTag?: string | null;
};

type PostPageDto = {
  posts: PostSummaryDto[];
  nextCursor: number | null;
};

export function createPostApi(http: JsonDeleteApiClient) {
  return {
    async categories(): Promise<PostCategory[]> {
      const categories = await http.get<PostCategory[]>("/posts/categories");
      return categories.map(({ code, name }) => ({ code, name }));
    },
    async list(input: { category: string; cursor?: string }): Promise<PostPage> {
      const query = new URLSearchParams({
        category: input.category,
        size: String(PAGE_SIZE),
      });
      if (input.cursor) query.set("cursor", input.cursor);
      const page = await http.get<PostPageDto>(`/posts?${query}`);
      return {
        posts: page.posts.map(toSummary),
        nextCursor: page.nextCursor === null ? null : toId(page.nextCursor, "커서"),
      };
    },
    async get(postId: string): Promise<PostDetail> {
      return toDetail(await http.get<PostDto>(`/posts/${encodeURIComponent(postId)}`));
    },
    registerView(postId: string): Promise<void> {
      return http.postEmpty(`/posts/${encodeURIComponent(postId)}/views`, { omitBody: true });
    },
    async create(input: PostInput): Promise<string> {
      const created = await http.post<{ postId: number }>("/posts", toRequest(input, "create"));
      return toId(created.postId, "글 id");
    },
    async update(postId: string, input: PostInput): Promise<PostDetail> {
      return toDetail(
        await http.put<PostDto>(`/posts/${encodeURIComponent(postId)}`, toRequest(input, "update")),
      );
    },
    async remove(postId: string): Promise<void> {
      await http.delete(`/posts/${encodeURIComponent(postId)}`);
    },
    async setLike(postId: string, liked: boolean): Promise<PostLike> {
      const path = `/posts/${encodeURIComponent(postId)}/like`;
      return toLike(liked ? await http.put<unknown>(path) : await http.deleteJson<unknown>(path));
    },
    async setBookmark(postId: string, bookmarked: boolean): Promise<PostBookmark> {
      const path = `/posts/${encodeURIComponent(postId)}/bookmark`;
      return toBookmark(bookmarked ? await http.put<unknown>(path) : await http.deleteJson<unknown>(path));
    },
  };
}

export type PostApi = ReturnType<typeof createPostApi>;

function toRequest({ category, title, body, attachmentIds }: PostInput, operation: "create" | "update") {
  const fields = { category, title, body };
  if (attachmentIds === undefined) return fields;
  if (!Array.isArray(attachmentIds)) throw new ApplicationError("VALIDATION", "첨부 사진 정보를 확인해 주세요.");
  const ids = Array.from(attachmentIds, (id) => {
    const value = typeof id === "string" && /^[1-9]\d*$/.test(id) ? Number(id) : NaN;
    if (!Number.isSafeInteger(value)) throw new ApplicationError("VALIDATION", "첨부 사진 정보를 확인해 주세요.");
    return value;
  });
  return operation === "update" || ids.length > 0 ? { ...fields, attachmentIds: ids } : fields;
}

function toPhotoUrl(value: unknown): string {
  if (typeof value !== "string" || !value.trim()) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 사진 경로를 읽을 수 없어요.");
  }
  return value;
}

function toAttachment(dto: unknown): PostAttachment {
  if (typeof dto !== "object" || dto === null || !("assetId" in dto) || !("contentUrl" in dto) || !("thumbnailUrl" in dto)) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 첨부 사진을 읽을 수 없어요.");
  }
  return {
    assetId: toId(dto.assetId, "사진 id"),
    contentUrl: toPhotoUrl(dto.contentUrl),
    thumbnailUrl: toPhotoUrl(dto.thumbnailUrl),
  };
}

function toCount(value: unknown, label: string): number {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 0) {
    throw new ApplicationError("INVALID_RESPONSE", `서버가 보낸 ${label} 수를 읽을 수 없어요.`);
  }
  return value;
}

function toLike(dto: unknown): PostLike {
  if (typeof dto !== "object" || dto === null || !("liked" in dto) || typeof dto.liked !== "boolean" || !("likeCount" in dto)) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 좋아요 정보를 읽을 수 없어요.");
  }
  return { liked: dto.liked, likeCount: toCount(dto.likeCount, "좋아요") };
}

function toBookmark(dto: unknown): PostBookmark {
  if (typeof dto !== "object" || dto === null || !("bookmarked" in dto) || typeof dto.bookmarked !== "boolean" || !("bookmarkCount" in dto)) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 북마크 정보를 읽을 수 없어요.");
  }
  return { bookmarked: dto.bookmarked, bookmarkCount: toCount(dto.bookmarkCount, "북마크") };
}

// 서버는 탈퇴한 작성자의 태그를 null로 준다. 그때는 닉네임도 보여 주지 않는다 (#607-S3)
function toAuthor(dto: { authorNickname?: string | null; authorTag?: string | null }): PostAuthor {
  return typeof dto.authorNickname === "string" && typeof dto.authorTag === "string"
    ? { nickname: dto.authorNickname, tag: dto.authorTag }
    : null;
}

function toSummary(dto: PostSummaryDto): PostSummary {
  const fields = {
    id: toId(dto.postId, "글 id"),
    category: dto.category,
    categoryName: dto.categoryName,
    title: dto.title,
    authorId: toNullableId(dto.authorId, "작성자 id"),
    author: toAuthor(dto),
    createdAt: dto.createdAt,
  };
  if (dto.hidden === true) {
    return { ...fields, hidden: true, preview: null, thumbnailUrl: null, commentCount: null, ...hiddenReactions };
  }
  if (typeof dto.preview !== "string") {
    throw new ApplicationError("INVALID_RESPONSE", "서버 처리 결과를 확인하지 못했어요. 다시 확인해 주세요.");
  }
  return {
    ...fields,
    hidden: false,
    preview: dto.preview,
    thumbnailUrl: dto.thumbnailUrl === null ? null : toPhotoUrl(dto.thumbnailUrl),
    commentCount: toCount(dto.commentCount, "댓글"),
    ...(dto.viewCount === undefined ? {} : { viewCount: toCount(dto.viewCount, "조회수") }),
    ...toLike(dto),
    ...toBookmark(dto),
  };
}

function toDetail(dto: PostDto): PostDetail {
  const authorId = toNullableId(dto.authorId, "작성자 id");
  const author = authorId === null ? null : toAuthor(dto);
  const fields = {
    id: toId(dto.postId, "글 id"),
    category: dto.category,
    categoryName: dto.categoryName,
    title: dto.title,
    authorId,
    author,
    authorAvatarUrl: author && typeof dto.authorAvatarUrl === "string"
      ? dto.authorAvatarUrl.trim() || null
      : null,
    createdAt: dto.createdAt,
    updatedAt: dto.updatedAt,
  };
  if (dto.hidden === true) {
    if (typeof dto.hiddenNotice !== "string" || !dto.hiddenNotice.trim()) {
      throw new ApplicationError("INVALID_RESPONSE", "서버 처리 결과를 확인하지 못했어요. 다시 확인해 주세요.");
    }
    return {
      ...fields, hidden: true, hiddenNotice: dto.hiddenNotice, body: null, attachments: [],
      commentCount: null, viewCount: null, ...hiddenReactions,
    };
  }
  if (typeof dto.body !== "string") {
    throw new ApplicationError("INVALID_RESPONSE", "서버 처리 결과를 확인하지 못했어요. 다시 확인해 주세요.");
  }
  if (!Array.isArray(dto.attachments)) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 첨부 사진 목록을 읽을 수 없어요.");
  }
  return {
    ...fields,
    hidden: false,
    body: dto.body,
    attachments: dto.attachments.map(toAttachment),
    commentCount: toCount(dto.commentCount, "댓글"),
    viewCount: toCount(dto.viewCount, "조회수"),
    ...toLike(dto),
    ...toBookmark(dto),
  };
}
