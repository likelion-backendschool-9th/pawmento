import type { ApiClient } from "../../../lib/http/apiClient.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type {
  PostAttachment,
  PostCategory,
  PostDetail,
  PostInput,
  PostPage,
  PostSummary,
} from "../types/post.ts";
import { toId, toNullableId } from "./responseId.ts";

const PAGE_SIZE = 20;

type PostSummaryDto = {
  postId: number;
  category: string;
  categoryName: string;
  title: string;
  preview: string;
  authorId: number | null;
  createdAt: string;
  thumbnailUrl: unknown;
  commentCount: unknown;
};

type PostDto = {
  postId: number;
  category: string;
  categoryName: string;
  title: string;
  body: string;
  authorId: number | null;
  createdAt: string;
  updatedAt: string;
  attachments: unknown;
  commentCount: unknown;
};

type PostPageDto = {
  posts: PostSummaryDto[];
  nextCursor: number | null;
};

export function createPostApi(http: ApiClient) {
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

function toCommentCount(value: unknown): number {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 0) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 댓글 수를 읽을 수 없어요.");
  }
  return value;
}

function toSummary(dto: PostSummaryDto): PostSummary {
  return {
    id: toId(dto.postId, "글 id"),
    category: dto.category,
    categoryName: dto.categoryName,
    title: dto.title,
    preview: dto.preview,
    authorId: toNullableId(dto.authorId, "작성자 id"),
    createdAt: dto.createdAt,
    thumbnailUrl: dto.thumbnailUrl === null ? null : toPhotoUrl(dto.thumbnailUrl),
    commentCount: toCommentCount(dto.commentCount),
  };
}

function toDetail(dto: PostDto): PostDetail {
  if (!Array.isArray(dto.attachments)) {
    throw new ApplicationError("INVALID_RESPONSE", "서버가 보낸 첨부 사진 목록을 읽을 수 없어요.");
  }
  return {
    id: toId(dto.postId, "글 id"),
    category: dto.category,
    categoryName: dto.categoryName,
    title: dto.title,
    body: dto.body,
    authorId: toNullableId(dto.authorId, "작성자 id"),
    createdAt: dto.createdAt,
    updatedAt: dto.updatedAt,
    attachments: dto.attachments.map(toAttachment),
    commentCount: toCommentCount(dto.commentCount),
  };
}
