// 디자인 체험용 데이터. 서버 계정에는 표시하지 않는다.
export type FeedPost = {
  id: string;
  authorId: string;
  author: string;
  authorTag: string;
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
export const demoFeedVisitor = {
  id: "feed-coco",
  nickname: "코코네",
  tag: "0412",
};
export function demoFeedPosts(accountId: string, nickname: string): FeedPost[] {
  return [
    {
      id: "feed-1",
      authorId: accountId,
      author: nickname,
      authorTag: "0724",
      handle: "me",
      title: "아무 일 없어 더 좋았던 오후",
      body: "햇살 좋은 자리에 나란히 앉아 한참을 쉬었어요. 이런 평범한 하루를 오래 기억하고 싶어요.",
      photo: "reference:running",
      date: "2026.12.05",
      likeCount: 12,
      commentCount: 3,
      bookmarkCount: 4,
      liked: true,
      bookmarked: false,
    },
    {
      id: "feed-2",
      authorId: "feed-coco",
      author: "코코네",
      authorTag: "0412",
      handle: "코코네-0412",
      title: "우리의 속도로 걷기",
      body: "조금 천천히 걸으니 그동안 지나쳤던 것들이 보여요. 오늘도 함께 걸어줘서 고마워.",
      photo: "reference:sunset",
      date: "2026.12.04",
      likeCount: 28,
      commentCount: 6,
      bookmarkCount: 9,
      liked: true,
      bookmarked: true,
    },
    {
      id: "feed-3",
      authorId: accountId,
      author: nickname,
      authorTag: "0724",
      handle: "me",
      title: "작은 낮잠, 커다란 행복",
      body: "좋아하는 인형을 베고 잠든 모습. 깨우지 않으려고 발소리도 살금살금.",
      photo: "reference:sleeping",
      date: "2026.12.03",
      likeCount: 8,
      commentCount: 2,
      bookmarkCount: 3,
      liked: false,
      bookmarked: true,
    },
    {
      id: "feed-4",
      authorId: accountId,
      author: nickname,
      authorTag: "0724",
      handle: "me",
      title: "오늘 발견한 작은 습관",
      body: "이름을 부르면 고개를 살짝 기울여요. 매일 보는데도 매번 새로운 귀여움이에요.",
      photo: "",
      date: "2026.12.02",
      likeCount: 5,
      commentCount: 0,
      bookmarkCount: 1,
      liked: false,
      bookmarked: false,
    },
    {
      id: "feed-5",
      authorId: "feed-coco",
      author: "코코네",
      authorTag: "0412",
      handle: "코코네-0412",
      title: "가장 좋아하는 자리",
      body: "포근한 오후를 차곡차곡 모으는 중이에요.",
      photo: "reference:portrait",
      date: "2026.12.01",
      likeCount: 17,
      commentCount: 4,
      bookmarkCount: 6,
      liked: false,
      bookmarked: true,
    },
  ];
}
