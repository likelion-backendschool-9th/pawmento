import assert from "node:assert/strict";
import test from "node:test";
import { createCommentApi } from "../features/community/api/commentApi.ts";
import { createPostApi } from "../features/community/api/postApi.ts";
import { selectCommunitySource } from "../features/community/source.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

const commentsPath = "/api/v1/posts/1/comments";
const listPostsPath = "/api/v1/posts?category=LIFE&size=20";
const getPostPath = "/api/v1/posts/1";
const commentDto = {
  commentId: 12,
  authorId: 5,
  authorNickname: "하루",
  authorTag: "A1B2",
  authorAvatarUrl: "/api/v1/members/5/profile-photos/avatar?v=10",
  body: "저도 같은 마음이었어요.",
  createdAt: "2026-12-07T00:00:00Z",
  edited: false,
};
const postDto = {
  postId: 1,
  category: "LIFE",
  categoryName: "반려 생활",
  title: "하루의 일상",
  authorId: 5,
  createdAt: commentDto.createdAt,
  viewCount: 0,
  liked: false,
  likeCount: 0,
  bookmarked: false,
  bookmarkCount: 0,
};

test("#365-S13 #859-S4 댓글 목록 20개와 작성자·커서, 글 목록·상세의 댓글 수를 변환하고 탈퇴 작성자 번호는 null로 둔다", async () => {
  const comments = Array.from({ length: 19 }, (_, index) => ({
    ...commentDto,
    commentId: 12 + index,
    authorId: 5 + index,
    authorAvatarUrl: index === 0 ? commentDto.authorAvatarUrl : null,
  }));
  const withdrawn = { ...commentDto, commentId: 31, authorId: null, authorNickname: "탈퇴한 회원입니다", authorTag: null };
  let commentCount: unknown = 21;

  const http = createApiClient({
    async fetch(url, init) {
      assert.equal(init?.method, "GET");
      switch (String(url)) {
        case `${commentsPath}?size=20`:
          return Response.json({ comments: [...comments, withdrawn], nextCursor: 31 });
        case `${commentsPath}?size=20&cursor=31`:
          return Response.json({ comments: [{ ...commentDto, commentId: 32 }], nextCursor: null });
        case listPostsPath:
          return Response.json({ posts: [{ ...postDto, preview: "미리보기", thumbnailUrl: null, commentCount }], nextCursor: null });
        case getPostPath:
          return Response.json({ ...postDto, body: "본문", updatedAt: postDto.createdAt, attachments: [], commentCount });
        default:
          return assert.fail(`예상하지 않은 요청 ${url}`);
      }
    },
  });
  const source = selectCommunitySource({
    account: { id: "5", email: "a@example.com", nickname: "하루" },
    server: { posts: createPostApi(http), comments: createCommentApi(http) },
    demo: null,
  });
  assert.equal(source.kind, "server");

  const page = await source.comments.list({ postId: "1" });
  assert.deepEqual(page.comments.map(({ id, authorId, author, authorAvatarUrl }) => ({ id, authorId, author, authorAvatarUrl })), [
    ...comments.map(({ commentId, authorId, authorAvatarUrl }) => ({
      id: String(commentId), authorId: String(authorId), author: "하루#A1B2", authorAvatarUrl,
    })),
    { id: "31", authorId: null, author: "탈퇴한 회원입니다", authorAvatarUrl: null },
  ]);
  assert.ok(page.comments.slice(0, 19).every(({ authorWithdrawn }) => authorWithdrawn === false));
  assert.equal(page.comments[19].authorWithdrawn, true);
  assert.equal(page.nextCursor, "31");
  assert.equal((await source.comments.list({ postId: "1", cursor: page.nextCursor })).nextCursor, null);

  assert.equal((await source.posts.list({ category: "LIFE" })).posts[0].commentCount, 21);
  assert.equal((await source.posts.get("1")).commentCount, 21);

  for (const invalidCount of ["21", -1, 1.5]) {
    commentCount = invalidCount;
    const label = `댓글 수 ${JSON.stringify(invalidCount)}`;
    await assert.rejects(source.posts.list({ category: "LIFE" }), { code: "INVALID_RESPONSE" }, label);
    await assert.rejects(source.posts.get("1"), { code: "INVALID_RESPONSE" }, label);
  }
});

test("#365-S13 댓글 작성·수정·삭제는 POST·PUT·DELETE로 요청하고 서버 오류는 ApiError로 받는다", async () => {
  const body = "댓글을 고쳤어요.";
  const message = "다른 요청에서 댓글을 먼저 고치거나 지웠습니다. 다시 불러와 주세요.";
  const api = createCommentApi(createApiClient({
    async fetch(url, init) {
      switch (`${init?.method} ${url}`) {
        case `POST ${commentsPath}`:
          assert.equal(init?.body, JSON.stringify({ body: commentDto.body }));
          return Response.json({ commentId: 12 }, { status: 201 });
        case `PUT ${commentsPath}/12`:
          assert.equal(init?.body, JSON.stringify({ body }));
          return Response.json({ ...commentDto, body, edited: true });
        case `DELETE ${commentsPath}/12`:
          assert.equal(init?.body, undefined);
          return new Response(null, { status: 204 });
        case `PUT ${commentsPath}/13`:
          return Response.json({ code: "CONFLICT", message }, { status: 409 });
        default:
          return assert.fail(`예상하지 않은 요청 ${init?.method} ${url}`);
      }
    },
  }));

  assert.equal(await api.create("1", commentDto.body), "12");
  assert.deepEqual(await api.edit("1", "12", body), {
    id: "12", authorId: "5", author: "하루#A1B2", authorWithdrawn: false, authorAvatarUrl: commentDto.authorAvatarUrl,
    body, createdAt: commentDto.createdAt, edited: true,
  });
  assert.equal(await api.remove("1", "12"), undefined);
  await assert.rejects(api.edit("1", "13", body), { name: "ApiError", status: 409, code: "CONFLICT", message });
});
