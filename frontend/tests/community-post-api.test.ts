import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import test from "node:test";
import { createCommentApi } from "../features/community/api/commentApi.ts";
import { createPostApi } from "../features/community/api/postApi.ts";
import { selectCommunitySource } from "../features/community/source.ts";
import type { PostPage, PostSummary } from "../features/community/types/post.ts";
import { appendPosts, createPostListRequest, findPostListAnchor, pickCategory, type PostListState } from "../features/community/utils/postList.ts";
import type { Account } from "../features/member/types/account.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { authorFeedHref, authorLabel } from "../features/community/utils/author.ts";
import { parseFeedHandle } from "../features/mypage/api/feedApi.ts";

type Call = { url: string; method?: string; body?: unknown };
const reactions = { liked: true, likeCount: 2, bookmarked: false, bookmarkCount: 5 };
const hiddenReactions = { liked: null, likeCount: null, bookmarked: null, bookmarkCount: null };
const authorAvatarUrl = "/api/v1/members/3/profile-photos/avatar?v=11";

function server(respond: (call: Call) => Response) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      const call = {
        url: String(url),
        method: options?.method,
        body: options?.body ? JSON.parse(String(options.body)) : undefined,
      };
      calls.push(call);
      return respond(call);
    },
  });
  const api = createPostApi(http);
  return { api, calls, source: { posts: api, comments: createCommentApi(http) } };
}

function summaryDto(postId: number) {
  return {
    postId,
    category: "LIFE",
    categoryName: "반려 생활",
    title: `글 ${postId}`,
    preview: `미리보기 ${postId}`,
    authorId: 3,
    authorNickname: "보리 보호자",
    authorTag: "0101",
    createdAt: "2026-11-25T03:00:00Z",
    thumbnailUrl: null,
    commentCount: 0,
    ...reactions,
    hidden: false,
  };
}

const detailDto = {
  postId: 7,
  category: "MEMORIAL",
  categoryName: "추모 방식",
  title: "고친 제목",
  body: "고친 본문",
  authorId: 3,
  authorNickname: "보리 보호자",
  authorTag: "0101",
  authorAvatarUrl,
  createdAt: "2026-11-25T03:00:00Z",
  updatedAt: "2026-11-25T04:00:00Z",
  attachments: [],
  commentCount: 0,
  viewCount: 12,
  ...reactions,
  hidden: false,
  hiddenNotice: null,
};

const detail = {
  id: "7",
  category: "MEMORIAL",
  categoryName: "추모 방식",
  title: "고친 제목",
  body: "고친 본문",
  authorId: "3",
  author: { nickname: "보리 보호자", tag: "0101" },
  authorAvatarUrl,
  createdAt: "2026-11-25T03:00:00Z",
  updatedAt: "2026-11-25T04:00:00Z",
  attachments: [],
  commentCount: 0,
  viewCount: 12,
  ...reactions,
  hidden: false,
};

test("#104-S1 목록은 카테고리와 20개씩 요청하고, 서버의 숫자 id와 커서를 문자열로 바꾼다", async () => {
  const ids = Array.from({ length: 20 }, (_, index) => 50 - index);
  const { api, calls } = server(() =>
    Response.json({ posts: ids.map(summaryDto), nextCursor: 31 }),
  );

  const page = await api.list({ category: "LIFE" });

  assert.equal(calls[0].url, "/api/v1/posts?category=LIFE&size=20");
  assert.equal(calls[0].method, "GET");
  assert.equal(page.posts.length, 20);
  assert.deepEqual(page.posts[0], {
    id: "50",
    category: "LIFE",
    categoryName: "반려 생활",
    title: "글 50",
    preview: "미리보기 50",
    authorId: "3",
    author: { nickname: "보리 보호자", tag: "0101" },
    createdAt: "2026-11-25T03:00:00Z",
    thumbnailUrl: null,
    commentCount: 0,
    ...reactions,
    hidden: false,
  });
  assert.equal(page.nextCursor, "31");
});

test("#104-S1 다음 페이지는 커서를 붙여 요청하고, 마지막 페이지의 커서는 null이다", async () => {
  const { api, calls } = server(() =>
    Response.json({ posts: [summaryDto(5)], nextCursor: null }),
  );

  const page = await api.list({ category: "LIFE", cursor: "31" });

  assert.equal(calls[0].url, "/api/v1/posts?category=LIFE&size=20&cursor=31");
  assert.equal(page.nextCursor, null);
});

test("#1032-S8 목록은 누적 조회수와 0을 읽고 구버전 응답의 조회수는 undefined로 둔다", async () => {
  const { api } = server(() => Response.json({
    posts: [{ ...summaryDto(7), viewCount: 12 }, { ...summaryDto(6), viewCount: 0 }, summaryDto(5)],
    nextCursor: null,
  }));

  const page = await api.list({ category: "LIFE" });

  assert.deepEqual(page.posts.map(({ id, viewCount }) => [id, viewCount]), [
    ["7", 12], ["6", 0], ["5", undefined],
  ]);
});

test("#1032-S8 목록의 조회수가 음수이면 응답 읽기가 실패한다", async () => {
  const { api } = server(() =>
    Response.json({ posts: [{ ...summaryDto(7), viewCount: -1 }], nextCursor: null }),
  );

  await assert.rejects(api.list({ category: "LIFE" }), { code: "INVALID_RESPONSE" });
});

test("#1032-S7 열람 등록은 글의 views 경로로 본문 없이 POST를 보낸다", async () => {
  const { api, calls } = server(() => new Response(null, { status: 204 }));

  await api.registerView("7");

  assert.deepEqual(calls, [{ url: "/api/v1/posts/7/views", method: "POST", body: undefined }]);
});

test("#1032-S7 열람 등록이 403 CONSENT_REQUIRED를 받으면 onError를 부르고 요청은 실패한다", async () => {
  const notified: ApiError[] = [];
  const http = createApiClient({
    fetch: async () => Response.json({ code: "CONSENT_REQUIRED" }, { status: 403 }),
    onError: (error) => { notified.push(error); },
  });
  const api = createPostApi(http);

  await assert.rejects(api.registerView("7"), { name: "ApiError", status: 403, code: "CONSENT_REQUIRED" });
  assert.deepEqual(notified.map(({ status, code }) => ({ status, code })), [
    { status: 403, code: "CONSENT_REQUIRED" },
  ]);
});

test("#859-S4 글 목록과 상세에서 탈퇴 작성자 번호는 null로 두고 숫자 번호는 문자열로 바꾼다", async () => {
  const { api: listApi } = server(() =>
    Response.json({
      posts: [{ ...summaryDto(50), authorId: null }, summaryDto(49)],
      nextCursor: null,
    }),
  );
  const { api: detailApi } = server(() => Response.json({ ...detailDto, authorId: null }));

  const page = await listApi.list({ category: "LIFE" });
  assert.deepEqual(page.posts.map(({ authorId }) => authorId), [null, "3"]);
  assert.equal((await detailApi.get("7")).authorId, null);

  for (const authorId of [undefined, 0, -1, Number.MAX_SAFE_INTEGER + 1]) {
    const { api } = server(() =>
      Response.json({ posts: [{ ...summaryDto(50), authorId }], nextCursor: null }),
    );
    await assert.rejects(api.list({ category: "LIFE" }), { code: "INVALID_RESPONSE" }, String(authorId));
  }
});

test("#104-S1 안전한 정수를 넘는 id나 커서는 반올림된 값으로 바꾸지 않고 오류를 낸다", async () => {
  for (const body of [
    '{"posts":[{"postId":9007199254740993,"category":"LIFE","categoryName":"반려 생활","title":"t","preview":"p","authorId":3,"createdAt":"2026-11-25T03:00:00Z"}],"nextCursor":null}',
    '{"posts":[],"nextCursor":9007199254740993}',
  ]) {
    const { api } = server(() => new Response(body, { headers: { "Content-Type": "application/json" } }));
    await assert.rejects(api.list({ category: "LIFE" }), /읽을 수 없어요/);
  }
});

test("#104-S5 작성은 카테고리·제목·본문을 보내고 새 글 id를 문자열로 돌려준다", async () => {
  const { api, calls } = server(() => Response.json({ postId: 7 }, { status: 201 }));

  const id = await api.create({ category: "CARE", title: "노견 관절", body: "3개월 먹였어요" });

  assert.equal(id, "7");
  assert.deepEqual(calls, [
    {
      url: "/api/v1/posts",
      method: "POST",
      body: { category: "CARE", title: "노견 관절", body: "3개월 먹였어요" },
    },
  ]);
});

test("#605-S2 첨부한 사진 id는 숫자로 보내고 비어 있으면 생략하며 목록·상세의 사진 응답을 변환한다", async () => {
  const { api, calls } = server(() => Response.json({ postId: 7 }, { status: 201 }));
  const draft = { category: "CARE", title: "노견 관절", body: "3개월 먹였어요" };

  await api.create({ ...draft, attachmentIds: ["11", "12"] });
  await api.create({ ...draft, attachmentIds: [] });

  assert.deepEqual(calls[0].body, { ...draft, attachmentIds: [11, 12] });
  assert.deepEqual(calls[1].body, draft);

  const thumbnailUrl = "/api/v1/posts/50/attachments/11/thumbnail";
  const { api: listApi } = server(() =>
    Response.json({ posts: [{ ...summaryDto(50), thumbnailUrl }, summaryDto(49)], nextCursor: null }),
  );
  const page = await listApi.list({ category: "LIFE" });
  assert.equal(page.posts[0].thumbnailUrl, thumbnailUrl);
  assert.equal(page.posts[1].thumbnailUrl, null);

  const attachments = [12, 11].map((assetId) => ({
    assetId,
    contentUrl: `/api/v1/posts/7/attachments/${assetId}/content`,
    thumbnailUrl: `/api/v1/posts/7/attachments/${assetId}/thumbnail`,
  }));
  const { api: detailApi } = server(() => Response.json({ ...detailDto, attachments }));
  const post = await detailApi.get("7");
  assert.deepEqual(post.attachments, attachments.map((attachment) => ({
    ...attachment,
    assetId: String(attachment.assetId),
  })));
});

test("#104-S5 상세는 본문 전체와 수정 시각을 가진 글로 바꾼다", async () => {
  const { api, calls } = server(() => Response.json(detailDto));

  assert.deepEqual(await api.get("7"), detail);
  assert.equal(calls[0].url, "/api/v1/posts/7");
  assert.equal(calls[0].method, "GET");
});

test("#864-S13 숨긴 글 상세는 제목과 안내를 남기고, 공개 글의 null 댓글 수는 거절한다", async () => {
  const hiddenNotice = "운영 정책에 따라 숨겨진 글이에요.";
  const hiddenFields = {
    hidden: true, hiddenNotice, body: null, attachments: [], commentCount: null, viewCount: null, ...hiddenReactions,
  };
  const { api: hiddenApi } = server(() => Response.json({ ...detailDto, ...hiddenFields }));
  const { api: publicApi } = server(() => Response.json({ ...detailDto, commentCount: null }));

  assert.deepEqual(await hiddenApi.get("7"), { ...detail, ...hiddenFields });
  await assert.rejects(publicApi.get("7"), { code: "INVALID_RESPONSE" });
});

test("#864-S13 공개 글과 숨긴 글이 섞인 목록을 읽고, 공개 항목의 null 댓글 수는 거절한다", async () => {
  const hiddenFields = { hidden: true, preview: null, thumbnailUrl: null, commentCount: null };
  const hiddenDto = { ...summaryDto(7), ...hiddenFields, ...hiddenReactions };
  const publicDto = { ...summaryDto(8), commentCount: 2 };
  const { api } = server(() => Response.json({ posts: [publicDto, hiddenDto], nextCursor: null }));
  const { api: invalidApi } = server(() =>
    Response.json({ posts: [{ ...publicDto, commentCount: null }, hiddenDto], nextCursor: null }),
  );

  const page = await api.list({ category: "LIFE" });
  assert.deepEqual(page.posts.map(({ id, title, hidden, preview, thumbnailUrl, commentCount }) => ({
    id, title, hidden, preview, thumbnailUrl, commentCount,
  })), [
    { id: "8", title: "글 8", hidden: false, preview: "미리보기 8", thumbnailUrl: null, commentCount: 2 },
    { id: "7", title: "글 7", ...hiddenFields },
  ]);
  await assert.rejects(invalidApi.list({ category: "LIFE" }), { code: "INVALID_RESPONSE" });
});

test("#364-S13 목록과 상세에서 반응 수와 내 상태를 읽고 잘못된 공개 글 반응 값을 거절한다", async () => {
  const fields = ({ liked, likeCount, bookmarked, bookmarkCount }: Pick<PostSummary, keyof typeof reactions>) =>
    ({ liked, likeCount, bookmarked, bookmarkCount });
  const listWith = (overrides: object) => server(() => Response.json({
    posts: [{ ...summaryDto(7), ...overrides }, { ...summaryDto(8), ...hiddenReactions, hidden: true }],
    nextCursor: null,
  })).api.list({ category: "LIFE" });
  const getWith = (overrides: object) => server(() => Response.json({ ...detailDto, ...overrides })).api.get("7");

  assert.deepEqual((await listWith({})).posts.map(fields), [reactions, hiddenReactions]);
  assert.deepEqual(fields(await getWith({ liked: false, bookmarked: true })), { ...reactions, liked: false, bookmarked: true });

  for (const invalid of [{ liked: undefined }, { likeCount: "2" }, { bookmarked: 1 }, { bookmarkCount: -1 }]) {
    const label = Object.keys(invalid)[0];
    await assert.rejects(listWith(invalid), { code: "INVALID_RESPONSE" }, label);
    await assert.rejects(getWith(invalid), { code: "INVALID_RESPONSE" }, label);
  }
});

test("#364-S13 좋아요와 북마크를 PUT·DELETE로 보내고 서버의 반응 수를 받는다", async () => {
  const { api, calls } = server(({ url, method }) => {
    const active = method === "PUT";
    return url.endsWith("/like")
      ? Response.json({ liked: active, likeCount: active ? 4 : 3 })
      : Response.json({ bookmarked: active, bookmarkCount: active ? 8 : 6 });
  });

  assert.deepEqual(await api.setLike("7", true), { liked: true, likeCount: 4 });
  assert.deepEqual(await api.setLike("7", false), { liked: false, likeCount: 3 });
  assert.deepEqual(await api.setBookmark("7", true), { bookmarked: true, bookmarkCount: 8 });
  assert.deepEqual(await api.setBookmark("7", false), { bookmarked: false, bookmarkCount: 6 });
  assert.deepEqual(calls, [
    { url: "/api/v1/posts/7/like", method: "PUT", body: {} },
    { url: "/api/v1/posts/7/like", method: "DELETE", body: undefined },
    { url: "/api/v1/posts/7/bookmark", method: "PUT", body: {} },
    { url: "/api/v1/posts/7/bookmark", method: "DELETE", body: undefined },
  ]);
});

test("#104-S5 수정은 PUT으로 수정값을 보내고 서버가 돌려준 수정된 글을 돌려준다", async () => {
  const { api, calls } = server(() => Response.json(detailDto));

  const updated = await api.update("7", {
    category: "MEMORIAL",
    title: "고친 제목",
    body: "고친 본문",
    attachmentIds: [],
  });

  assert.deepEqual(updated, detail);
  assert.deepEqual(calls, [
    {
      url: "/api/v1/posts/7",
      method: "PUT",
      body: { category: "MEMORIAL", title: "고친 제목", body: "고친 본문", attachmentIds: [] },
    },
  ]);
});

test("#605-S2 형식이 다른 사진 응답과 안전한 정수를 넘는 첨부 요청을 거절한다", async () => {
  const list = server(() => Response.json({ posts: [{ ...summaryDto(7), thumbnailUrl: 11 }], nextCursor: null }));
  await assert.rejects(list.api.list({ category: "LIFE" }), { code: "INVALID_RESPONSE" });

  for (const attachments of [null, [{ assetId: "11", contentUrl: "/content", thumbnailUrl: "/thumbnail" }], [{ assetId: 11, contentUrl: null, thumbnailUrl: "/thumbnail" }]]) {
    const { api } = server(() => Response.json({ ...detailDto, attachments }));
    await assert.rejects(api.get("7"), { code: "INVALID_RESPONSE" }, JSON.stringify(attachments));
  }

  const { api, calls } = server(() => Response.json({ postId: 7 }));
  await assert.rejects(api.create({ category: "CARE", title: "제목", body: "본문", attachmentIds: ["9007199254740993"] }), { code: "VALIDATION" });
  assert.deepEqual(calls, []);
});

test("#104-S5 삭제는 DELETE를 보내고 204를 받으면 오류 없이 끝난다", async () => {
  const { api, calls } = server(() => new Response(null, { status: 204 }));

  await api.remove("7");

  assert.deepEqual(calls, [{ url: "/api/v1/posts/7", method: "DELETE", body: undefined }]);
});

test("#104-S5 409를 받으면 서버의 코드와 문구를 가진 ApiError가 난다", async () => {
  const message = "다른 요청에서 글을 먼저 고치거나 지웠습니다. 다시 불러와 주세요.";
  const { api } = server(() =>
    Response.json({ code: "CONFLICT", message }, { status: 409 }),
  );

  await assert.rejects(
    api.update("7", { category: "CARE", title: "제목", body: "본문" }),
    (error) =>
      error instanceof ApiError &&
      error.status === 409 &&
      error.code === "CONFLICT" &&
      error.message === message,
  );
});

function demoLife(seen: string[]) {
  return {
    async load() {
      seen.push("demo.load");
      return { posts: [{ id: "demo-1", title: "데모 글" }] };
    },
  };
}

const httpAccount: Account = { id: "3", email: "a@example.com", nickname: "다윗" };
const demoAccount: Account = { ...httpAccount, id: "demo-member", demo: true };

test("#104-S9 데모 계정이면 브라우저 데모 글을 쓰고 글 API를 부르지 않는다", async () => {
  const seen: string[] = [];
  const { source: apis, calls } = server(() => assert.fail("데모 계정은 글 API를 부르지 않는다"));

  const source = selectCommunitySource({ account: demoAccount, server: apis, demo: demoLife(seen) });

  assert.equal(source.kind, "demo");
  if (source.kind !== "demo") return;
  const state = await source.demo.load();
  assert.deepEqual(state.posts.map((post) => post.id), ["demo-1"]);
  assert.deepEqual(seen, ["demo.load"]);
  assert.deepEqual(calls, []);
});

test("#104-S9 가입·로그인한 계정이면 글 API를 쓰고 데모 저장소를 부르지 않으며, 서버 글이 실패해도 데모 글로 대신하지 않는다", async () => {
  const seen: string[] = [];
  const { source: apis, calls } = server(() =>
    Response.json({ posts: [summaryDto(9)], nextCursor: null }),
  );

  const source = selectCommunitySource({ account: httpAccount, server: apis, demo: demoLife(seen) });

  assert.equal(source.kind, "server");
  if (source.kind !== "server") return;
  const page = await source.posts.list({ category: "LIFE" });
  assert.deepEqual(page.posts.map((post) => post.id), ["9"]);
  assert.equal(calls.length, 1);
  assert.deepEqual(seen, []);

  // 서버 글이 실패해도 데모 글로 대신하지 않고 오류를 올린다
  const failing = server(() => new Response(null, { status: 500 }));
  const failingSource = selectCommunitySource({ account: httpAccount, server: failing.source, demo: demoLife(seen) });
  assert.equal(failingSource.kind, "server");
  if (failingSource.kind !== "server") return;
  await assert.rejects(failingSource.posts.list({ category: "LIFE" }), ApiError);
  assert.deepEqual(seen, []);
});

test("#104-S9 의존성 조립은 같은 HTTP 클라이언트로 글 API를 만든다", () => {
  const composition = readFileSync(resolve("app/composition.ts"), "utf8");
  assert.match(composition, /posts:\s*createPostApi\(http\)/);
});

const serverCategories = [
  { code: "LIFE", name: "반려 생활" },
  { code: "CARE", name: "건강·돌봄" },
  { code: "FUNERAL", name: "장례 정보" },
  { code: "MEMORIAL", name: "추모 방식" },
  { code: "MEMORY", name: "기억 나누기" },
];

test("#104-S12 주소의 카테고리가 서버에 있으면 그대로, 없거나 비면 첫 카테고리를 고른다", () => {
  assert.equal(pickCategory(serverCategories, "CARE"), "CARE");
  assert.equal(pickCategory(serverCategories, "NOPE"), "LIFE");
  assert.equal(pickCategory(serverCategories, ""), "LIFE");
  assert.equal(pickCategory(serverCategories, null), "LIFE");
  assert.equal(pickCategory([], "CARE"), undefined);
});

test("#607-S1 #607-S3 글 목록과 상세는 작성자 닉네임·태그를 받고, 태그가 없는 탈퇴한 작성자는 작성자 없음(null)으로 둔다", async () => {
  const withdrawn = { authorId: null, authorNickname: null, authorTag: null };
  const { api } = server(() => Response.json({ posts: [summaryDto(50), { ...summaryDto(49), ...withdrawn }], nextCursor: null }));
  const page = await api.list({ category: "LIFE" });
  assert.deepEqual(page.posts.map(({ author }) => author), [{ nickname: "보리 보호자", tag: "0101" }, null]);

  const { api: detailApi } = server(() => Response.json({ ...detailDto, ...withdrawn }));
  const withdrawnPost = await detailApi.get("7");
  assert.equal(withdrawnPost.author, null);
  assert.equal(withdrawnPost.authorAvatarUrl, null);

  // 화면 표시: 닉네임#태그, 탈퇴한 작성자는 안내 문구
  assert.deepEqual(page.posts.map(({ author }) => authorLabel(author)), ["보리 보호자#0101", "탈퇴한 회원입니다"]);

  // 작성자를 누르면 갈 피드: 남의 글은 /feed/닉네임-태그, 내 글은 /me, 탈퇴한 작성자는 링크 없음 (#361-S6)
  assert.equal(authorFeedHref({ nickname: "보리 보호자", tag: "0101" }, false), "/feed/%EB%B3%B4%EB%A6%AC%20%EB%B3%B4%ED%98%B8%EC%9E%90-0101");
  assert.equal(authorFeedHref({ nickname: "보리 보호자", tag: "0101" }, true), "/me");
  assert.equal(authorFeedHref(null, false), null);

  // Next.js가 [handle]을 한 번 디코딩해 넘기므로, 닉네임 속 '%20' 글자도 그대로 돌아와 같은 회원을 찾는다 (#1004 리뷰)
  const literal = authorFeedHref({ nickname: "보리%20보호자", tag: "0101" }, false)!;
  const handle = decodeURIComponent(literal.slice("/feed/".length));
  assert.deepEqual(parseFeedHandle(handle), { nickname: "보리%20보호자", tag: "0101" });
});

function summaries(from: number, to: number): PostSummary[] {
  const posts: PostSummary[] = [];
  for (let postId = from; postId >= to; postId -= 1) {
    posts.push({
      id: String(postId),
      category: "LIFE",
      categoryName: "반려 생활",
      title: `글 ${postId}`,
      preview: `미리보기 ${postId}`,
      authorId: "3",
      author: { nickname: "보리 보호자", tag: "0101" },
      createdAt: "2026-11-25T03:00:00Z",
      thumbnailUrl: null,
      commentCount: 0,
      ...reactions,
      hidden: false,
    });
  }
  return posts;
}

test("#104-S13 더 보기로 받은 글을 뒤에 이어 붙이고, 겹친 글은 한 번만 둔다", () => {
  const merged = appendPosts(summaries(25, 6), summaries(6, 1));

  assert.deepEqual(
    merged.map((post) => post.id),
    summaries(25, 1).map((post) => post.id),
  );
});

test("#1032-S3 카테고리를 바꾸면 늦게 도착한 이전 카테고리의 글을 표시하지 않는다", async () => {
  const lifeNext = Promise.withResolvers<PostPage>();
  const carePosts = summaries(50, 50).map((post) => ({ ...post, category: "CARE" }));
  const visible: PostListState[] = [];
  const onChange = (state: PostListState) => visible.push(state);
  const life = createPostListRequest({
    category: "LIFE",
    fetchPage: async ({ cursor }) => cursor ? lifeNext.promise : { posts: summaries(25, 6), nextCursor: "6" },
    onChange,
  });
  await life.load();
  const pending = life.load();
  life.cancel();
  const care = createPostListRequest({
    category: "CARE",
    fetchPage: async () => ({ posts: carePosts, nextCursor: null }),
    onChange,
  });
  await care.load();
  lifeNext.resolve({ posts: summaries(5, 1), nextCursor: null });
  await pending;

  assert.deepEqual(visible.at(-1), {
    kind: "ready",
    loaded: { posts: carePosts, nextCursor: null, pageCount: 1 },
  });
});

test("#1032-S3 목록 끝 이벤트가 겹쳐도 현재 커서를 한 번만 요청한다", async () => {
  const careNext = Promise.withResolvers<PostPage>();
  const calls: { category: string; cursor?: string }[] = [];
  const visible: PostListState[] = [];
  const first = summaries(25, 6).map((post) => ({ ...post, category: "CARE" }));
  const last = summaries(6, 1).map((post) => ({ ...post, category: "CARE" }));
  const care = createPostListRequest({
    category: "CARE",
    fetchPage: async (input) => {
      calls.push(input);
      return input.cursor ? careNext.promise : { posts: first, nextCursor: "6" };
    },
    onChange: (state) => visible.push(state),
  });
  await care.load();
  const pending = care.load();
  await Promise.all([care.load(), care.load()]);
  careNext.resolve({ posts: last, nextCursor: null });
  await pending;

  assert.deepEqual(calls, [{ category: "CARE", cursor: undefined }, { category: "CARE", cursor: "6" }]);
  assert.deepEqual(visible.at(-1), {
    kind: "ready",
    loaded: { posts: [...first, ...last.slice(1)], nextCursor: null, pageCount: 2 },
  });
});

test("#1032-S10 새 글이 앞에 쌓이면 새 커서를 따라가 읽던 글의 위치를 복원한다", async () => {
  const restore = { ids: summaries(25, 1).map((post) => post.id), anchorId: "4", offset: 200, pageCount: 2 };
  const requests: (string | undefined)[] = [];
  const visible: PostListState[] = [];
  const list = createPostListRequest({
    category: "LIFE",
    restore,
    fetchPage: async ({ cursor }) => {
      requests.push(cursor);
      if (!cursor) return { posts: summaries(45, 26), nextCursor: "26" };
      if (cursor === "26") return { posts: summaries(25, 6), nextCursor: "6" };
      return { posts: summaries(5, 1), nextCursor: null };
    },
    onChange: (state) => visible.push(state),
  });
  await list.load();

  assert.deepEqual(requests, [undefined, "26", "6"]);
  const result = visible.at(-1);
  assert.equal(result?.kind, "ready");
  assert.equal(findPostListAnchor(restore, result.loaded.posts), "4");
});
