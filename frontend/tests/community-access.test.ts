import assert from "node:assert/strict";
import { register } from "node:module";
import test from "node:test";
import {
  peekPostDraft,
  postDraftKey,
  postDraftToDiscard,
  savePostDraft,
  takePostDraft,
} from "../features/community/utils/postDraft.ts";
import type { ServerPet, ServerPetState } from "../features/pet/types/ServerPet.ts";
import type { AccessRecheckState } from "../features/pet/utils/serverPetSelection.ts";
import type { PostLike, PostBookmark } from "../features/community/types/post.ts";
import { ApiError } from "../lib/http/apiClient.ts";

// Node에서 화면 훅을 실행하지 않고 usePosts의 오류 처리와 반응 저장 함수를 불러온다.
const resolveClientImports = `
  let frontend;
  let usePostsUrl;
  const clientHooks = {
    "next/navigation": "useRouter",
    "@/app/AppProvider": "useApp",
    "@/features/pet/hooks/SelectedServerPet": "useOptionalSelectedPetContext",
  };

  export function initialize(options) {
    ({ frontend, usePostsUrl } = options);
  }

  export function resolve(specifier, context, nextResolve) {
    if (context.parentURL !== usePostsUrl) return nextResolve(specifier, context);
    const hook = clientHooks[specifier];
    if (hook) {
      const source = "export function " + hook + "() { throw new Error('이 테스트에서는 화면 훅을 부르지 않습니다.'); }";
      return { url: "data:text/javascript," + encodeURIComponent(source), shortCircuit: true };
    }
    if (specifier.startsWith("@/")) {
      return nextResolve(new URL(specifier.slice(2) + ".ts", frontend).href, context);
    }
    return nextResolve(specifier, context);
  }
`;

register(`data:text/javascript,${encodeURIComponent(resolveClientImports)}`, {
  data: {
    frontend: new URL("../", import.meta.url).href,
    usePostsUrl: new URL("../features/community/hooks/usePosts.ts", import.meta.url).href,
  },
});

const { communityFailure, recheckCommunityPet, savePostReaction, waitForPendingReactions } =
  await import("../features/community/hooks/usePosts.ts");

test("#364-S7 [동시성] 같은 계정·세션·반응 종류의 저장만 끝날 때까지 기다린다", async () => {
  const session = { accountId: "1", sessionGeneration: 3 };
  const liked = { liked: false, likeCount: 1 };
  const bookmarked = { bookmarked: false, bookmarkCount: 0 };
  const first = Promise.withResolvers<PostLike>();
  const later = Promise.withResolvers<PostLike>();
  const otherAccount = Promise.withResolvers<PostLike>();
  const olderSession = Promise.withResolvers<PostLike>();
  const bookmark = Promise.withResolvers<PostBookmark>();
  const setBookmark = () => bookmark.promise;
  const savingFirst = savePostReaction({ setLike: () => first.promise, setBookmark }, "1", liked, session);
  void savePostReaction({ setLike: () => otherAccount.promise, setBookmark }, "1", liked, { ...session, accountId: "2" });
  void savePostReaction({ setLike: () => olderSession.promise, setBookmark }, "1", liked, { ...session, sessionGeneration: 2 });
  void savePostReaction({ setLike: () => first.promise, setBookmark }, "2", bookmarked, session);

  try {
    let ready = false;
    const waiting = waitForPendingReactions(session, "like").then(() => { ready = true; });
    await new Promise<void>((resolve) => setImmediate(resolve));
    assert.equal(ready, false);

    const savingLater = savePostReaction({ setLike: () => later.promise, setBookmark }, "3", liked, session);
    first.resolve(liked);
    assert.deepEqual(await savingFirst, liked);
    await new Promise<void>((resolve) => setImmediate(resolve));
    assert.equal(ready, false);

    const failure = new Error("좋아요 취소 실패");
    later.reject(failure);
    await assert.rejects(savingLater, failure);
    await new Promise<void>((resolve) => setImmediate(resolve));
    assert.equal(ready, true);
    await waiting;
  } finally {
    first.resolve(liked);
    later.resolve(liked);
    otherAccount.resolve(liked);
    olderSession.resolve(liked);
    bookmark.resolve(bookmarked);
  }
});

test("#790-S7 임시 글은 같은 계정·세션·글에서 한 번만 복원하고 저장 뒤 지운다", () => {
  const newPost = postDraftKey("1", 3);
  const editPost = postDraftKey("1", 3, "42");
  const draft = { category: "CARE", title: "콩이의 산책", body: "오늘 기록", error: "반려동물이 필요합니다." };
  const editedDraft = { ...draft, title: "고친 산책 기록" };
  savePostDraft(newPost, draft);
  savePostDraft(editPost, editedDraft);

  assert.equal(takePostDraft(postDraftKey("2", 3)), undefined);
  assert.equal(takePostDraft(postDraftKey("1", 4)), undefined);
  assert.equal(takePostDraft(postDraftKey("1", 3, "43")), undefined);
  assert.deepEqual(peekPostDraft(newPost), draft);
  assert.deepEqual(takePostDraft(newPost, draft), draft);
  assert.equal(takePostDraft(newPost), undefined);

  // 렌더링 사이 더 최근 초안이 생겼다면 화면에 그린 초안만 소비한다.
  const latestDraft = { ...editedDraft, body: "나중에 입력한 기록" };
  savePostDraft(editPost, latestDraft);
  assert.equal(takePostDraft(editPost, editedDraft), undefined);
  assert.deepEqual(peekPostDraft(editPost), latestDraft);
  takePostDraft(editPost);
  assert.equal(takePostDraft(editPost), undefined);
});

test("#790-S7 재확인 뒤 폼이 남아 있으면 이번 실패의 임시 글만 지울 수 있다", () => {
  const key = postDraftKey("1", 5);
  const failedDraft = savePostDraft(key, {
    category: "CARE", title: "산책 기록", body: "본문", error: "반려동물이 필요합니다.",
  });

  assert.equal(postDraftToDiscard(failedDraft, false), undefined);
  assert.equal(peekPostDraft(key), failedDraft);
  assert.equal(postDraftToDiscard(undefined, true), undefined);

  const draftToDiscard = postDraftToDiscard(failedDraft, true);
  assert.equal(draftToDiscard, failedDraft);
  const newerDraft = savePostDraft(key, { ...failedDraft, title: "나중에 저장한 초안" });
  assert.equal(takePostDraft(key, draftToDiscard), undefined);
  assert.equal(peekPostDraft(key), newerDraft);

  assert.equal(takePostDraft(key, postDraftToDiscard(newerDraft, true)), newerDraft);
  assert.equal(peekPostDraft(key), undefined);
});

test("#790-S7 인증 실패는 로그인, 그 밖의 오류는 오류 표시만 부른다", async () => {
  const cases = [
    { cause: new ApiError(401, "UNAUTHORIZED", "로그인이 필요합니다."), expected: "toLogin" },
    { cause: new ApiError(403, "FORBIDDEN", "권한이 없습니다."), expected: "showError" },
    { cause: new Error("요청 실패"), expected: "showError" },
  ];

  for (const { cause, expected } of cases) {
    const calls: string[] = [];
    await communityFailure(cause, {
      toLogin: () => { calls.push("toLogin"); },
      recheckPet: async () => { calls.push("recheckPet"); return false; },
      showError: () => { calls.push("showError"); },
    });
    assert.deepEqual(calls, [expected], cause.message);
  }
});

test("#790-S7 반려동물 재확인 뒤 0마리가 확인된 경우에만 오류 표시를 생략한다", async () => {
  const cause = new ApiError(403, "PET_REQUIRED", "반려동물이 필요합니다.");
  const pet: ServerPet = {
    id: "1", name: "콩이", tag: "1", species: "DOG", mode: "ACTIVE", accessRole: "OWNER",
    birthday: null, birthYear: null, ageByYear: null, profilePhoto: null,
  };
  const cases = [
    {
      name: "접근 가능한 반려동물 없음",
      outcome: false,
      state: { status: "empty", pet: null, requestedId: null },
      remaining: { status: "idle" },
      showsError: false,
    },
    {
      name: "선택한 아이에 접근할 수 없고 남은 아이도 없음",
      outcome: false,
      state: { status: "forbidden", pet: null, requestedId: pet.id },
      remaining: { status: "done", remaining: 0 },
      showsError: false,
    },
    {
      name: "통신 실패로 선택한 아이를 확인하지 못함",
      outcome: false,
      state: { status: "error", pet: null, requestedId: pet.id },
      remaining: { status: "idle" },
      showsError: true,
    },
    {
      name: "선택한 아이에 여전히 접근 가능",
      outcome: true,
      state: { status: "ready", pet, requestedId: pet.id },
      remaining: { status: "idle" },
      showsError: true,
    },
    {
      name: "재확인 요청이 거부됨",
      outcome: new Error("재확인 실패"),
      state: { status: "error", pet: null, requestedId: pet.id },
      remaining: { status: "idle" },
      showsError: true,
    },
  ] satisfies {
    name: string;
    outcome: boolean | Error;
    state: ServerPetState;
    remaining: AccessRecheckState;
    showsError: boolean;
  }[];

  for (const { name, outcome, state, remaining, showsError } of cases) {
    const recheck = Promise.withResolvers<boolean>();
    let snapshot: ServerPetState = { status: "loading", pet: null, requestedId: pet.id };
    let recheckSnapshot: AccessRecheckState = { status: "checking" };
    const calls: string[] = [];
    const pending = communityFailure(cause, {
      toLogin: () => { calls.push("toLogin"); },
      recheckPet: () => {
        calls.push("recheckPet");
        return recheckCommunityPet({
          resolve: () => recheck.promise,
          getSnapshot: () => snapshot,
          getRecheckSnapshot: () => recheckSnapshot,
        });
      },
      showError: () => { calls.push("showError"); },
    });

    assert.deepEqual(calls, ["recheckPet"], "재확인 중에는 오류를 표시하지 않음");
    snapshot = state;
    recheckSnapshot = remaining;
    if (outcome instanceof Error) recheck.reject(outcome);
    else recheck.resolve(outcome);
    await pending;

    const expected = showsError ? ["recheckPet", "showError"] : ["recheckPet"];
    assert.deepEqual(calls, expected, name);
  }
});
