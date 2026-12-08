import assert from "node:assert/strict";
import test from "node:test";
import { createFeedApi, parseFeedHandle } from "../features/mypage/api/feedApi.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

function server(respond: (url: string) => Response) {
  const urls: string[] = [];
  const http = createApiClient({
    async fetch(url) {
      urls.push(String(url));
      return respond(String(url));
    },
  });
  return { api: createFeedApi(http), urls };
}

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

function postDto(postId: number, overrides: Record<string, unknown> = {}) {
  return {
    postId,
    title: `글 ${postId}`,
    preview: `미리보기 ${postId}`,
    authorId: 3,
    authorNickname: "초코-맛",
    authorTag: "1234",
    createdAt: "2026-11-30T16:00:00Z",
    thumbnailUrl: null,
    commentCount: 2,
    hidden: false,
    ...overrides,
  };
}

test("#361-S6 #361-S7 피드 주소로 프로필을 찾고, 없는 피드는 null이다", async () => {
  assert.deepEqual(parseFeedHandle("초코-맛-1234"), { nickname: "초코-맛", tag: "1234" });
  assert.equal(parseFeedHandle("초코-123"), null);
  assert.equal(parseFeedHandle("초코"), null);

  const found = server(() => json(200, { memberId: 3, nickname: "초코-맛", tag: "1234" }));
  assert.deepEqual(await found.api.profile("초코-맛", "1234"), { memberId: "3", nickname: "초코-맛", tag: "1234" });
  const query = new URL(found.urls[0], "http://localhost").searchParams;
  assert.equal(query.get("nickname"), "초코-맛");
  assert.equal(query.get("tag"), "1234");

  const missing = server(() => json(404, { code: "MEMBER_NOT_FOUND", message: "회원을 찾을 수 없습니다." }));
  assert.equal(await missing.api.profile("없는", "0000"), null);
});

test("#361-S3 작성자별 글을 피드 카드로 바꾸고 숨긴 글은 뺀다", async () => {
  const { api, urls } = server(() =>
    json(200, { posts: [postDto(9, { thumbnailUrl: "https://img/9.jpg" }), postDto(8, { hidden: true }), postDto(7)] }),
  );

  const visited = await api.authorPosts("3", false);
  const query = new URL(urls[0], "http://localhost").searchParams;
  assert.equal(query.get("authorId"), "3");
  assert.equal(query.get("size"), "50");
  assert.deepEqual(visited.map((post) => post.id), ["9", "7"]);
  assert.equal(visited[0].handle, "초코-맛-1234");
  assert.equal(visited[0].photo, "https://img/9.jpg");
  assert.equal(visited[1].photo, "");
  // UTC 11/30 16:00은 한국 날짜로 12/1이다
  assert.equal(visited[0].date, "2026.12.01");
  assert.equal(visited[0].commentCount, 2);

  const own = await api.authorPosts("3", true);
  assert.equal(own[0].handle, "me");
});
