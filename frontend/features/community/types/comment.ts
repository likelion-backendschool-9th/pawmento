export type Comment = {
  id: string;
  authorId: string | null;
  author: string;
  authorWithdrawn: boolean;
  authorAvatarUrl: string | null;
  body: string;
  createdAt: string;
  edited: boolean;
};

export type CommentPage = {
  comments: Comment[];
  nextCursor: string | null;
};
