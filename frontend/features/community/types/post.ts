// 서버 글 API(/api/v1/posts)의 화면 타입. 데모 화면의 Post는 community.ts에 있다.

export type PostCategory = {
  code: string;
  name: string;
};

// 작성자의 닉네임#태그. null이면 탈퇴한 작성자다 (#607-S3, #361-S18)
export type PostAuthor = { nickname: string; tag: string } | null;

type PostMetadata = {
  id: string;
  category: string;
  categoryName: string;
  title: string;
  authorId: string | null;
  author: PostAuthor;
  createdAt: string;
};

export type PostLike = { liked: boolean; likeCount: number };
export type PostBookmark = { bookmarked: boolean; bookmarkCount: number };
type PostReactions = PostLike & PostBookmark;
type HiddenPostReactions = { [Field in keyof PostReactions]: null };

export type PostSummary = PostMetadata & (
  | (PostReactions & { hidden: false; preview: string; thumbnailUrl: string | null; commentCount: number; viewCount?: number })
  | (HiddenPostReactions & { hidden: true; preview: null; thumbnailUrl: null; commentCount: null; viewCount?: never })
);

export type PostAttachment = {
  assetId: string;
  contentUrl: string;
  thumbnailUrl: string;
};

type PostDetailMetadata = PostMetadata & { updatedAt: string; authorAvatarUrl: string | null };

export type PublicPostDetail = PostDetailMetadata & PostReactions & {
  hidden: false;
  body: string;
  attachments: PostAttachment[];
  commentCount: number;
  viewCount: number;
};

export type HiddenPostDetail = PostDetailMetadata & HiddenPostReactions & {
  hidden: true;
  hiddenNotice: string;
  body: null;
  attachments: [];
  commentCount: null;
  viewCount: null;
};

export type PostDetail = PublicPostDetail | HiddenPostDetail;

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
