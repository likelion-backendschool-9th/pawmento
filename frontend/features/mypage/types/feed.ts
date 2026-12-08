export type FeedPost = {
  id: string;
  authorId: string;
  author: string;
  authorTag?: string;
  likeCount: number;
  commentCount: number;
  bookmarkCount: number;
  handle: string;
  title: string;
  body: string;
  photo: string;
  date: string;
  liked: boolean;
  bookmarked: boolean;
};

export type ServerFeedPost = Omit<FeedPost, "authorId" | "handle"> & {
  authorId: string | null;
  handle: string | null;
};
