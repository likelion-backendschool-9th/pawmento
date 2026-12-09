import assert from "node:assert/strict";
import test from "node:test";
import { createFeedApi, decodeFeedHandle, parseFeedHandle, profilePhotoAssetId } from "../features/mypage/api/feedApi.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

const invalidResponse = { code: "INVALID_RESPONSE" };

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
    likeCount: 0,
    liked: false,
    bookmarkCount: 0,
    bookmarked: false,
    hidden: false,
    ...overrides,
  };
}

test("#361-S6 #361-S7 피드 주소로 프로필을 찾고, 없는 피드는 null이다", async () => {
  assert.deepEqual(parseFeedHandle("초코-맛-1234"), { nickname: "초코-맛", tag: "1234" });
  assert.equal(parseFeedHandle("초코-123"), null);
  assert.equal(parseFeedHandle("초코"), null);

  const found = server(() => json(200, { memberId: 3, nickname: "초코-맛", tag: "1234" }));
  // 소개·사진이 없는 옛 응답도 빈 소개와 사진 없음으로 읽는다 (#1096)
  assert.deepEqual(await found.api.profile("초코-맛", "1234"), {
    memberId: "3", nickname: "초코-맛", tag: "1234", bio: "", avatarUrl: null, coverUrl: null,
  });
  const query = new URL(found.urls[0], "http://localhost").searchParams;
  assert.equal(query.get("nickname"), "초코-맛");
  assert.equal(query.get("tag"), "1234");

  const missing = server(() => json(404, { code: "MEMBER_NOT_FOUND", message: "회원을 찾을 수 없습니다." }));
  assert.equal(await missing.api.profile("없는", "0000"), null);

  // 반올림된 Long id로 다른 회원 피드를 열지 않는다 (#990 리뷰)
  const rounded = server(() => json(200, { memberId: Number.MAX_SAFE_INTEGER + 2, nickname: "초코", tag: "1234" }));
  await assert.rejects(rounded.api.profile("초코", "1234"), invalidResponse);
});

test("#361-S6 운영에서 인코딩된 채로 온 피드 주소를 한 번만 풀어 한글 닉네임을 읽는다 (12/9 QA)", () => {
  const korean = encodeURIComponent("김선아-9730");
  assert.deepEqual(parseFeedHandle(decodeFeedHandle(korean)), { nickname: "김선아", tag: "9730" });
  // 닉네임에 '%20'이 있으면 링크가 %2520으로 만든다. 한 번만 풀어야 원래 닉네임이 남는다
  const percent = encodeURIComponent("초코%20-1234");
  assert.equal(percent, "%EC%B4%88%EC%BD%94%2520-1234");
  assert.deepEqual(parseFeedHandle(decodeFeedHandle(percent)), { nickname: "초코%20", tag: "1234" });
  assert.equal(decodeFeedHandle("초코-맛-1234"), "초코-맛-1234");
  assert.equal(decodeFeedHandle("%E0%A4%A-1234"), "%E0%A4%A-1234");
});

test("#364-S7 좋아요·북마크 목록의 경로와 서버 순서, 북마크 값과 다음 커서를 받는다", async () => {
  const { api, urls } = server((url) => json(200, {
    nextCursor: url.includes("/liked") ? 17 : null,
    posts: url.includes("/liked")
      ? [
          postDto(2, { createdAt: "2026-11-25T10:00:00Z", liked: true, bookmarked: true, bookmarkCount: 4 }),
          postDto(8, { liked: true, bookmarkCount: 7 }),
        ]
      : [
          postDto(8, { bookmarked: true, bookmarkCount: 7 }),
          postDto(2, { createdAt: "2026-12-01T10:00:00Z", bookmarked: true, bookmarkCount: 4, authorId: null, authorTag: null }),
        ],
  }));

  const liked = await api.reactionPosts("liked", "3");
  const bookmarked = await api.reactionPosts("bookmarked", "3");

  assert.deepEqual(urls, ["/api/v1/posts/liked?size=50", "/api/v1/posts/bookmarked?size=50"]);
  assert.deepEqual(liked.posts.map(({ id, bookmarked, bookmarkCount }) => [id, bookmarked, bookmarkCount]), [
    ["2", true, 4], ["8", false, 7],
  ]);
  assert.deepEqual(bookmarked.posts.map(({ id, bookmarked, bookmarkCount }) => [id, bookmarked, bookmarkCount]), [
    ["8", true, 7], ["2", true, 4],
  ]);
  assert.equal(liked.nextCursor, "17");
  assert.equal(bookmarked.nextCursor, null);
  assert.equal(bookmarked.posts[1].handle, null);
  assert.equal(bookmarked.posts[1].author, "탈퇴한 회원입니다");
});

test("#364-S7 숨긴 글을 걸러 반응 목록이 비어도 다음 커서를 유지한다", async () => {
  const { api } = server(() => json(200, { posts: [postDto(1, { hidden: true })], nextCursor: 3 }));
  assert.deepEqual(await api.reactionPosts("bookmarked", "3"), { posts: [], nextCursor: "3" });
});

test("#361-S3 작성자별 글을 피드 카드로 바꾸고 숨긴 글은 뺀다", async () => {
  const { api, urls } = server(() =>
    json(200, { posts: [postDto(9, { thumbnailUrl: "https://img/9.jpg", likeCount: 3, liked: true }), postDto(8, { hidden: true }), postDto(7)] }),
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
  // 좋아요 수와 내가 눌렀는지는 서버 값을 쓴다 (#992 리뷰)
  assert.equal(visited[0].likeCount, 3);
  assert.equal(visited[0].liked, true);
  assert.equal(visited[1].liked, false);

  const own = await api.authorPosts("3", true);
  assert.equal(own[0].handle, "me");

  // 범위를 벗어난 글 id·작성자 id는 피드 카드로 바꾸지 않는다 (#990 리뷰)
  const badPost = server(() => json(200, { posts: [postDto(Number.MAX_SAFE_INTEGER + 2)] }));
  await assert.rejects(badPost.api.authorPosts("3", false), invalidResponse);
  const badAuthor = server(() => json(200, { posts: [postDto(9, { authorId: Number.MAX_SAFE_INTEGER + 2 })] }));
  await assert.rejects(badAuthor.api.authorPosts("3", false), invalidResponse);
});

test("#1096-S4 피드 프로필의 소개·사진 주소를 읽고, 사진 id를 주소에서 꺼내며, 저장은 소개와 숫자 사진 id를 보낸다", async () => {
  const avatarUrl = "/api/v1/members/3/profile-photos/avatar?v=41";
  const found = server(() => json(200, {
    memberId: 3, nickname: "초코", tag: "1234", bio: "느린 산책을 좋아해요",
    avatarUrl, coverUrl: "https://evil.example/cover.png",
  }));
  assert.deepEqual(await found.api.profile("초코", "1234"), {
    memberId: "3", nickname: "초코", tag: "1234", bio: "느린 산책을 좋아해요",
    avatarUrl, coverUrl: null,
  }, "서버의 프로필 사진 주소 모양이 아니면 사진이 없는 것으로 본다");
  assert.equal(profilePhotoAssetId(avatarUrl), "41");
  assert.equal(profilePhotoAssetId(null), null);
  assert.equal(profilePhotoAssetId("data:image/png;base64,AAAA"), null, "고른 사진의 미리보기는 사진 id가 아니다");

  const requests: { url: string; method?: string; body?: unknown }[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      requests.push({ url: String(url), method: options?.method, body: options?.body ? JSON.parse(String(options.body)) : undefined });
      return new Response(null, { status: 204 });
    },
  });
  await createFeedApi(http).updateProfile({ bio: "안녕하세요", avatarAssetId: "41", coverAssetId: null });
  assert.deepEqual(requests, [{
    url: "/api/v1/members/me/profile", method: "PATCH",
    body: { bio: "안녕하세요", avatarAssetId: 41, coverAssetId: null },
  }]);

  // 프로필 사진은 반려동물 없이 회원 소유로 올린다
  const uploads: { url: string; body?: unknown }[] = [];
  const mediaHttp = createApiClient({
    async fetch(url, options) {
      uploads.push({ url: String(url), body: options?.body ? JSON.parse(String(options.body)) : undefined });
      return json(201, {
        assetId: 7, petId: null, purpose: "MEMBER_PROFILE", type: "IMAGE", status: "PENDING",
        expiresAt: "2026-12-09T10:00:00Z",
      });
    },
  });
  const media = createMediaUploadApi(mediaHttp, "MEMBER_PROFILE");
  const file = new File([new Uint8Array([1])], "me.png", { type: "image/png" });
  const created = await media.create(null, file);
  assert.equal(created.assetId, "7");
  assert.equal(uploads[0].url, "/api/v1/media/uploads");
  assert.deepEqual(uploads[0].body, { purpose: "MEMBER_PROFILE", filename: "me.png", mimeType: "image/png", sizeBytes: 1 });
  await assert.rejects(media.create("5", file), /파일 정보를 확인해 주세요/, "반려동물을 붙이면 보내지 않는다");
  assert.equal(uploads.length, 1);
});
