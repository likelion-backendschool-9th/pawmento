import test from "node:test";
import assert from "node:assert/strict";
import { initialLifeState } from "../mocks/handlers/BrowserLifeRepository.ts";
import { createLifeUseCases } from "../mocks/handlers/lifeUseCases.ts";
import { demoCommunityFeed } from "../mocks/demoFeed.ts";
import type { LifeState } from "../features/shell/types/life.ts";

function setup() {
  let state = initialLifeState();
  let id = 0;
  const life = createLifeUseCases(
    {
      load: async () => structuredClone(state),
      save: async (next: LifeState) => {
        state = structuredClone(next);
      },
    },
    {
      generate: async () => {
        throw Error("피드에서 AI 호출 금지");
      },
    },
    { id: () => `new-feed-${++id}`, now: () => "2026-12-07T09:00:00.000Z" },
  );
  return life;
}
const actor = { id: "demo", name: "보리네", isAdmin: false };
test("#727-S1 피드에서 연결하는 글은 커뮤니티 원문과 같고 수정·반응이 반영된다", async () => {
  const life = setup();
  await life.registerMember(actor);
  const post = (await life.load()).posts.find((post) => post.id === "feed-1")!;
  await life.savePost(
    actor,
    {
      category: post.category,
      title: "바꾼 원문 제목",
      body: "커뮤니티에서 바꾼 내용",
      photoUrl: post.photoUrl,
    },
    post.id,
  );
  await life.togglePost(actor, post.id, "likes");
  await life.togglePost(actor, post.id, "bookmarks");
  await life.saveComment(actor, post.id, "피드에서 남긴 댓글");
  const state = await life.load();
  const entry = demoCommunityFeed(state, actor.id, actor.name, "0724").find(
    (item) => item.id === post.id,
  )!;
  assert.equal(entry.title, "바꾼 원문 제목");
  assert.equal(entry.body, "커뮤니티에서 바꾼 내용");
  assert.equal(
    entry.likeCount,
    state.posts.find((item) => item.id === entry.id)!.likes.length,
  );
  assert.equal(entry.liked, false);
  assert.equal(entry.bookmarked, true);
  assert.equal(entry.bookmarkCount, post.bookmarks.length + 1);
  assert.equal(entry.commentCount, 4);
});
test("#727-S2 지운 데모 원문은 다시 진입해도 피드에 복원되지 않는다", async () => {
  const life = setup();
  await life.registerMember(actor);
  await life.deletePost(actor, "feed-1");
  await life.registerMember(actor);
  const state = await life.load();
  assert.equal(
    state.posts.some((post) => post.id === "feed-1"),
    false,
  );
  assert.equal(
    demoCommunityFeed(state, actor.id, actor.name, "0724").some(
      (post) => post.id === "feed-1",
    ),
    false,
  );
  assert.equal(state.posts.filter((post) => post.id === "feed-3").length, 1);
});
test("#727-S3 새 데모 계정에는 다른 계정의 예시 글을 본인 글로 추가하지 않는다", async () => {
  const life = setup();
  await life.registerMember({
    id: "fresh-demo",
    name: "새 가족",
    isAdmin: false,
  });
  assert.equal(
    (await life.load()).posts.some((post) => post.authorId === "fresh-demo"),
    false,
  );
});
