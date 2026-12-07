// 서버 글 API(/api/v1/posts)의 화면 타입. 데모 화면의 Post는 community.ts에 있다.

export type PostCategory = {
  code: string;
  name: string;
};

export type PostSummary = {
  id: string;
  category: string;
  categoryName: string;
  title: string;
  preview: string;
  authorId: string | null;
  createdAt: string;
  thumbnailUrl: string | null;
  commentCount: number;
};

export type PostAttachment = {
  assetId: string;
  contentUrl: string;
  thumbnailUrl: string;
};

export type PostDetail = {
  id: string;
  category: string;
  categoryName: string;
  title: string;
  body: string;
  authorId: string | null;
  createdAt: string;
  updatedAt: string;
  attachments: PostAttachment[];
  commentCount: number;
};

export type PostPage = {
  posts: PostSummary[];
  nextCursor: string | null;
};

export type PostInput = {
  category: string;
  title: string;
  body: string;
  attachmentIds?: readonly string[];
};
