import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { Comment, CommentPage } from "../types/comment.ts";
import { toId, toNullableId } from "./responseId.ts";

const PAGE_SIZE = 20;

type CommentDto = {
  commentId: unknown;
  authorId: unknown;
  authorNickname: string;
  authorTag: string | null;
  authorAvatarUrl: unknown;
  body: string;
  createdAt: string;
  edited: boolean;
};

type CommentPageDto = {
  comments: CommentDto[];
  nextCursor: unknown;
};

export function createCommentApi(http: ApiClient) {
  return {
    async list({ postId, cursor }: { postId: string; cursor?: string }): Promise<CommentPage> {
      const query = new URLSearchParams({ size: String(PAGE_SIZE) });
      if (cursor) query.set("cursor", cursor);
      const page = await http.get<CommentPageDto>(`${commentsPath(postId)}?${query}`);
      return {
        comments: page.comments.map(toComment),
        nextCursor: page.nextCursor === null ? null : toId(page.nextCursor, "커서"),
      };
    },
    async create(postId: string, body: string): Promise<string> {
      const created = await http.post<{ commentId: unknown }>(commentsPath(postId), { body });
      return toId(created.commentId, "댓글 id");
    },
    async edit(postId: string, commentId: string, body: string): Promise<Comment> {
      const updated = await http.put<CommentDto>(`${commentsPath(postId)}/${encodeURIComponent(commentId)}`, { body });
      return toComment(updated);
    },
    async remove(postId: string, commentId: string): Promise<void> {
      await http.delete(`${commentsPath(postId)}/${encodeURIComponent(commentId)}`);
    },
  };
}

export type CommentApi = ReturnType<typeof createCommentApi>;

function commentsPath(postId: string): string {
  return `/posts/${encodeURIComponent(postId)}/comments`;
}

function toComment(dto: CommentDto): Comment {
  const authorId = toNullableId(dto.authorId, "작성자 id");
  const authorWithdrawn = authorId === null || dto.authorTag === null;
  return {
    id: toId(dto.commentId, "댓글 id"),
    authorId,
    author: authorWithdrawn ? "탈퇴한 회원입니다" : `${dto.authorNickname}#${dto.authorTag}`,
    authorWithdrawn,
    authorAvatarUrl: !authorWithdrawn && typeof dto.authorAvatarUrl === "string"
      ? dto.authorAvatarUrl.trim() || null
      : null,
    body: dto.body,
    createdAt: dto.createdAt,
    edited: dto.edited,
  };
}
