import assert from "node:assert/strict";
import test from "node:test";
import { createDiaryReadApi, type EntryDto } from "../features/diary/api/diaryReadApi.ts";
import { geminiDataCenterLocationsUrl, geminiRecipients, geminiTransferContact, geminiTransferCountries } from "../features/legal/geminiTransfer.ts";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { createQuestionReadApi } from "../features/question/api/questionReadApi.ts";
import { createPostcardApi, getPostcardImage, mailboxRequestFailure, mailboxUsageFailure, removeConfirmedPostcard, type PostcardApi, type ServerPostcard } from "../features/postcard/api/postcardApi.ts";
import { postcardHtml } from "../features/postcard/utils/downloadPostcard.ts";
import { mailboxDetailView, retryPostcardParam, watchPostcard, type MailboxDetailFailure } from "../features/postcard/utils/mailboxDetail.ts";
import {
  canRequestPostcard, createPostcardSubmission, drawMailboxMemory, postcardOverseasTransferConsentNotice,
  postcardThirdPartyConsentNotice, restoreMailboxMemory,
} from "../features/postcard/utils/mailboxMemory.ts";
import { appendMailboxPage, canRetryPostcardRequest, loadMailboxUsage, mailboxAccess, mailboxNextCursor, mailboxRoute, removeFromMailbox } from "../features/postcard/utils/mailboxView.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";

const mailboxPath = "/pets/10/garden/mailbox";
const composePath = "/pets/10/garden/postcards/new";
const usagePath = "/api/v1/postcards/usage?petId=10";
const usage = { beta: true, dailyLimit: 3, usedToday: 1, remainingToday: 2 };
const confirmedPostcard = { thirdPartyConsent: true, overseasTransferConsent: true, adultConfirmed: true } as const;
const postcardConsentBody = { ...confirmedPostcard, consentVersion: 1 };
const owner = { id: "10", mode: "GARDEN", accessRole: "OWNER" } as const;
const card: ServerPostcard = {
  postcardId: 1, petId: 10, source: { kind: "DIARY", id: 7 }, status: "COMPLETED",
  title: "낙엽", text: "함께 걷던 날", note: "공원 벤치", errorMessage: null,
  imageUrl: "/api/v1/postcards/1/image?petId=10", createdAt: "2026-12-03T00:00:00Z", completedAt: "2026-12-03T00:01:00Z",
};
const processing: ServerPostcard = { ...card, status: "PROCESSING", title: "", text: "", imageUrl: null, completedAt: null };
const detailPath = "/api/v1/postcards/1?petId=10";
const answerPhoto = "/api/v1/questions/answers/5/attachments/8/thumbnail?petId=10";

function diary(diaryId: number, memberId: number): EntryDto {
  return {
    diaryId, petId: 10, author: { memberId, displayName: "작성자" }, createdBy: memberId,
    title: null, content: `다이어리 ${diaryId}`, recordedDate: "2026-12-03", version: 1,
    attachments: [], location: null, createdAt: card.createdAt, updatedAt: card.createdAt,
  };
}

function answer(answerId: number, memberId: number) {
  return {
    answerId, author: { memberId }, question: "가장 좋아하던 산책길은 어디였나요?",
    content: `질문 답변 ${answerId}`, attachments: answerId === 5 ? [
      { type: "IMAGE", available: false, thumbnailUrl: null },
      { type: "AUDIO", available: true, thumbnailUrl: null },
      { type: "IMAGE", available: true, thumbnailUrl: answerPhoto },
      { type: "IMAGE", available: true, thumbnailUrl: "/api/v1/questions/answers/5/attachments/9/thumbnail?petId=10" },
    ] : [],
  };
}

function memoryServer(diaryCount: number, answerCount: number, filterAuthor = true) {
  const diaries = [diary(99, 2), ...Array.from({ length: diaryCount }, (_, index) => diary(7 + index, 1))];
  const answers = [answer(99, 2), ...Array.from({ length: answerCount }, (_, index) => answer(5 + index, 1))];
  const requests: string[] = [];
  const http = createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.method, "GET");
    assert.equal(init?.credentials, "include");
    requests.push(String(url));
    const { pathname, searchParams } = new URL(String(url), "https://pawmento.test");
    if (pathname === "/api/v1/members/me") return Response.json({ id: 1, email: "owner@example.org", nickname: "보호자" });
    assert.equal(searchParams.get("petId"), "10");
    assert.equal(searchParams.has("mode"), false);
    const page = Number(searchParams.get("page"));
    const size = Number(searchParams.get("size"));
    function result<T extends { author: { memberId: number | string } }>(records: T[]) {
      const visible = filterAuthor ? records.filter(({ author }) => String(author.memberId) === searchParams.get("authorMemberId")) : records;
      return Response.json({
        page, size, totalElements: visible.length, totalPages: Math.ceil(visible.length / size),
        items: visible.slice(page * size, (page + 1) * size),
      });
    }
    if (pathname === "/api/v1/diaries") return result(diaries);
    if (pathname === "/api/v1/questions/answers") return result(answers);
    throw new Error(`예상하지 않은 요청 ${init?.method} ${url}`);
  } });
  const dependencies = { member: createMemberApi(http), diaryRead: createDiaryReadApi(http), api: createPostcardApi(http) };
  return {
    requests,
    draw: (random: () => number) => drawMailboxMemory(dependencies, owner.id, new AbortController().signal, random),
  };
}

const diaryPage = (page: number) => `/api/v1/diaries?petId=10&authorMemberId=1&page=${page}&size=1`;
const answerPage = (page: number) => `/api/v1/questions/answers?petId=10&authorMemberId=1&page=${page}&size=1`;
const memberPath = "/api/v1/members/me";

test("#129-S3 본인 기록 수를 합쳐 뽑고 선택한 기록과 질문 원문을 보여 준다", async () => {
  const { draw, requests } = memoryServer(23, 7);
  for (const [index, selectedPage, expected] of [
    [0, diaryPage(0), { source: { kind: "DIARY", id: 7 }, content: "다이어리 7" }],
    [22, diaryPage(22), { source: { kind: "DIARY", id: 29 }, content: "다이어리 29" }],
    [23, answerPage(0), { source: { kind: "QUESTION_ANSWER", id: 5 }, question: answer(5, 1).question, content: "질문 답변 5", photoUrl: answerPhoto }],
    [29, answerPage(6), { source: { kind: "QUESTION_ANSWER", id: 11 }, question: answer(11, 1).question, content: "질문 답변 11" }],
  ] as const) {
    assert.deepEqual(await draw(() => (index + 0.5) / 30), { kind: "memory", photoUrl: null, ...expected }, `뽑은 번호 ${index}`);
    assert.deepEqual(requests.splice(0).sort(), [memberPath, diaryPage(0), answerPage(0), selectedPage].sort());
  }
});

test("#129-S3 일기가 없으면 답변에서만 뽑고 두 목록이 비면 기록을 남길 길을 보여 준다", async () => {
  const answersOnly = memoryServer(0, 7);
  assert.deepEqual(await answersOnly.draw(() => 0.99), {
    kind: "memory", source: { kind: "QUESTION_ANSWER", id: 11 },
    question: answer(11, 1).question, content: "질문 답변 11", photoUrl: null,
  });
  assert.deepEqual(answersOnly.requests.sort(), [memberPath, diaryPage(0), answerPage(0), answerPage(6)].sort());

  const empty = memoryServer(0, 0);
  assert.deepEqual(await empty.draw(() => assert.fail("후보가 없으면 무작위 수를 뽑을 수 없어요.")), {
    kind: "empty", title: "내가 쓴 기록이 없어요",
    links: [
      { href: "/pets/10/diary/new", label: "다이어리 쓰기" },
      { href: "/pets/10/questions/history", label: "질문 보러 가기" },
    ],
  });
  assert.deepEqual(empty.requests.sort(), [memberPath, diaryPage(0), answerPage(0)].sort());

  const unfiltered = memoryServer(0, 0, false);
  await assert.rejects(unfiltered.draw(() => 0), { code: "INVALID_RESPONSE" });
  await assert.rejects(unfiltered.draw(() => 0.9), { code: "INVALID_RESPONSE" });
});

test("#892-S1 두 동의 고지를 제공하고 세 확인이 모두 있어야 엽서를 요청한다", async () => {
  const thirdParty = postcardThirdPartyConsentNotice;
  const overseas = postcardOverseasTransferConsentNotice;
  assert.deepEqual(geminiRecipients, ["Google Cloud Korea LLC", "Google Asia Pacific Pte. Ltd.", "Google LLC"]);
  for (const [label, notice] of [["제3자 제공", thirdParty], ["국외 이전", overseas]] as const) {
    assert.deepEqual(notice.recipients, geminiRecipients, label);
    assert.equal(notice.purpose, "엽서 그림 생성, Google의 오용 감시", label);
    assert.equal(notice.items, "다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류", label);
    assert.equal(notice.retention, "오용 감시 기록 55일", label);
  }
  assert.match(thirdParty.abuseMonitoring, /55일 동안 보관/);
  assert.match(thirdParty.abuseMonitoring, /정책 집행용 모델 학습에만/);
  assert.match(thirdParty.abuseMonitoring, /안전 필터에 걸린 내용은 권한을 받은 Google 직원이 볼 수 있어요/);
  assert.equal(thirdParty.refusal, "동의하지 않을 수 있어요. 동의하지 않으면 AI 엽서를 만들 수 없어요");

  assert.equal(geminiTransferCountries, "미국, 대만, 일본, 말레이시아, 싱가포르, 아일랜드, 네덜란드, 독일, 벨기에, 덴마크, 핀란드, 노르웨이, 영국, 칠레 및 그 밖에 Google 또는 그 대리인의 시설이 있는 나라");
  assert.equal(overseas.countries, geminiTransferCountries);
  assert.equal(overseas.locationExplanation, "처리 지역은 Google이 정하므로 미리 특정할 수 없어요.");
  assert.equal(geminiDataCenterLocationsUrl, "https://datacenters.google/locations/");
  assert.equal(overseas.locationsUrl, geminiDataCenterLocationsUrl);
  assert.equal(geminiTransferContact, "googlekrsupport@google.com");
  assert.equal(overseas.contact, geminiTransferContact);
  assert.equal(overseas.timingAndMethod, "엽서를 요청할 때 네트워크로 보내요");
  assert.equal(overseas.refusal, "체크하지 않으면 보내지 않아요. 그러면 AI 엽서를 만들 수 없어요");

  const bodies: unknown[] = [];
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(String(url), "/api/v1/postcards?petId=10");
    assert.equal(init?.method, "POST");
    assert.equal(init?.credentials, "include");
    const body = JSON.parse(String(init?.body));
    bodies.push(body);
    return Response.json({ postcardId: body.source.kind === "DIARY" ? 61 : 1, status: "PROCESSING" }, { status: 202 });
  } }));
  const submitDiary = createPostcardSubmission(api, owner.id);
  for (const [thirdPartyConsent, overseasTransferConsent, adultConfirmed] of [
    [false, false, false],
    [false, false, true],
    [false, true, false],
    [false, true, true],
    [true, false, false],
    [true, false, true],
    [true, true, false],
  ]) {
    const confirmations = { thirdPartyConsent, overseasTransferConsent, adultConfirmed };
    const draft = { source: card.source, ...confirmations };
    assert.equal(canRequestPostcard(draft), false, JSON.stringify(confirmations));
    assert.equal(submitDiary(draft), undefined, JSON.stringify(confirmations));
  }
  assert.deepEqual(bodies, []);
  const diaryDraft = { source: card.source, ...confirmedPostcard };
  assert.equal(canRequestPostcard(diaryDraft), true);
  const request = submitDiary(diaryDraft);
  assert.equal(submitDiary(diaryDraft), undefined);
  assert.deepEqual(await request, { kind: "accepted", href: `${mailboxPath}/61` });
  assert.deepEqual(bodies, [{ source: { kind: "DIARY", id: 7 }, ...postcardConsentBody }]);

  const submitAnswer = createPostcardSubmission(api, owner.id);
  assert.deepEqual(await submitAnswer({ source: { kind: "QUESTION_ANSWER", id: 5 }, ...confirmedPostcard }), { kind: "accepted", href: `${mailboxPath}/1` });
  assert.deepEqual(bodies.slice(1), [{ source: { kind: "QUESTION_ANSWER", id: 5 }, ...postcardConsentBody }]);
});

const settlePromises = () => new Promise<void>((resolve) => setImmediate(resolve));

function showPostcard(api: PostcardApi, signal: AbortSignal, refreshUsage = () => {}) {
  const views: (ReturnType<typeof mailboxDetailView> | MailboxDetailFailure)[] = [];
  watchPostcard({
    load: (signal) => api.get(owner.id, card.postcardId, signal), signal, current: () => !signal.aborted,
    onCard: (next) => views.push(mailboxDetailView(next, composePath)),
    onFailure: (failure) => views.push(failure), refreshUsage,
  });
  return views;
}

test("#129-S4 3초마다 상세를 조회하고 완성되면 그림을 받은 뒤 늦은 응답을 무시한다", async (context) => {
  context.mock.timers.enable({ apis: ["setTimeout"] });
  const delayed = Promise.withResolvers<Response>();
  const replies = [Response.json(processing), delayed.promise, Response.json(processing), Response.json(card)];
  const signals: (AbortSignal | null | undefined)[] = [];
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(`${init?.method} ${url}`, `GET ${detailPath}`);
    signals.push(init?.signal);
    const reply = replies.shift();
    assert.ok(reply, "완성 이후에는 상세를 다시 조회하지 않아요.");
    return reply;
  } }));

  const old = new AbortController();
  const oldViews = showPostcard(api, old.signal);
  await settlePromises();
  assert.deepEqual(oldViews, [{ kind: "PROCESSING", label: "만드는 중" }]);
  context.mock.timers.tick(2999);
  assert.equal(signals.length, 1);
  context.mock.timers.tick(1);
  context.mock.timers.tick(9000);
  assert.equal(signals.length, 2, "대기 중인 조회와 다음 조회가 겹치지 않아요.");
  old.abort();
  assert.equal(signals[1]?.aborted, true);

  const current = new AbortController();
  const views = showPostcard(api, current.signal);
  await settlePromises();
  context.mock.timers.tick(3000);
  await settlePromises();
  assert.deepEqual(views.at(-1), { kind: "COMPLETED", label: "완성", card, imageAlt: "완성된 엽서 그림" });
  const completed = views.at(-1);
  assert.ok(completed?.kind === "COMPLETED" && completed.card.imageUrl);

  const images: string[] = [];
  const fetchImage: typeof fetch = async (url, init) => {
    images.push(String(url));
    assert.equal(init?.credentials, "include");
    return new Response("그림 데이터", { headers: { "Content-Type": "image/png" } });
  };
  context.mock.method(globalThis, "fetch", fetchImage);
  const artwork = await getPostcardImage(completed.card.imageUrl, current.signal);
  assert.deepEqual(images, [card.imageUrl]);
  assert.equal(artwork.type, "image/png");
  assert.equal(await artwork.text(), "그림 데이터");
  assert.doesNotMatch(`${completed.label} ${completed.imageAlt}`, /데모 엽서|원본 사진/);

  delayed.resolve(Response.json(processing));
  await settlePromises();
  context.mock.timers.tick(9000);
  assert.equal(oldViews.length, 1);
  assert.equal(views.at(-1), completed);
  assert.equal(signals.length, 4);
  current.abort();
});

test("#129-S5 생성이 실패하면 서버 문구와 다시 만들기를 보여 주고 남은 횟수를 갱신한다", async (context) => {
  context.mock.timers.enable({ apis: ["setTimeout"] });
  const errorMessage = "엽서를 만들지 못했어요. 다시 요청해 주세요.";
  let detailRequests = 0;
  let remaining = 1;
  const api = createPostcardApi(createApiClient({ fetch: async (url) => {
    if (url === usagePath) return Response.json({ ...usage, remainingToday: remaining });
    assert.equal(url, detailPath);
    return Response.json(++detailRequests === 1 ? processing : { ...processing, status: "FAILED", errorMessage });
  } }));
  const controller = new AbortController();
  let usageResult = await loadMailboxUsage("mailbox", owner.id, api, controller.signal);
  assert.equal(usageResult?.remainingLabel, "오늘 내 남은 횟수 1장");
  const views = showPostcard(api, controller.signal, () => {
    void loadMailboxUsage("mailbox", owner.id, api, controller.signal)?.then((view) => { usageResult = view; });
  });
  await settlePromises();
  remaining = 2;
  context.mock.timers.tick(3000);
  await settlePromises();
  assert.deepEqual(views.at(-1), {
    kind: "FAILED", label: "생성 실패", message: errorMessage,
    recreate: { label: "다시 만들기", href: `${composePath}?retryPostcardId=1` },
  });
  assert.equal(usageResult?.remainingLabel, "오늘 내 남은 횟수 2장");
  context.mock.timers.tick(9000);
  assert.equal(detailRequests, 2);
  controller.abort();
});

test("#129-S5 상세 조회가 끊기면 자동 조회를 멈추고 다시 불러올 수 있다", async (context) => {
  context.mock.timers.enable({ apis: ["setTimeout"] });
  let detailRequests = 0;
  const api = createPostcardApi(createApiClient({ fetch: async (url) => {
    assert.equal(url, detailPath);
    detailRequests += 1;
    if (detailRequests === 2) throw new TypeError("연결이 끊겼어요.");
    return Response.json(processing);
  } }));
  const controller = new AbortController();
  const views = showPostcard(api, controller.signal);
  await settlePromises();
  context.mock.timers.tick(3000);
  await settlePromises();
  assert.deepEqual(views.at(-1), { kind: "message", message: "엽서를 불러오지 못했어요.", retryLabel: "다시 불러오기" });
  context.mock.timers.tick(9000);
  assert.equal(detailRequests, 2);

  controller.abort();
  const retry = new AbortController();
  const retried = showPostcard(api, retry.signal);
  await settlePromises();
  assert.equal(retried.at(-1)?.kind, "PROCESSING");
  assert.equal(detailRequests, 3);
  retry.abort();
});

test("#129-S6 재료 부족 안내에서 설명을 더해 같은 일기로 다시 요청한다", async () => {
  const message = "그림으로 만들 내용이 부족해요. 다른 기록을 고르거나 설명을 더해 주세요.";
  const note = "공원 벤치 옆에서 낙엽을 밟으며 놀았다";
  const bodies: unknown[] = [];
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    if (url === usagePath && init?.method === "GET") return Response.json(usage);
    assert.equal(`${init?.method} ${url}`, "POST /api/v1/postcards?petId=10");
    const body = JSON.parse(String(init?.body));
    bodies.push(body);
    if (body.note === undefined) return Response.json({ code: "CONFLICT", message }, { status: 409 });
    return Response.json({ postcardId: 2, status: "PROCESSING" }, { status: 202 });
  } }));
  const submit = createPostcardSubmission(api, owner.id);
  const draft = { source: card.source, ...confirmedPostcard };
  const requestBody = { source: card.source, ...postcardConsentBody };
  let refreshedUsage: ReturnType<typeof loadMailboxUsage>;
  assert.deepEqual(await submit(draft, () => { refreshedUsage = loadMailboxUsage("mailbox", owner.id, api); }), {
    kind: "conflict", message, redrawLabel: "다시 고르기", noteLabel: "설명 더하기",
  });
  assert.equal((await refreshedUsage)?.remainingLabel, "오늘 내 남은 횟수 2장");

  const draftWithRequiredNote = { ...draft, noteRequired: true };
  for (const invalid of ["", " \n\t ", "낙".repeat(201)]) {
    const invalidDraft = { ...draftWithRequiredNote, note: invalid };
    assert.equal(canRequestPostcard(invalidDraft), false, JSON.stringify(invalid));
    assert.equal(submit(invalidDraft), undefined);
  }
  assert.equal(canRequestPostcard({ ...draftWithRequiredNote, note: "낙".repeat(200) }), true);
  assert.deepEqual(bodies, [requestBody]);

  const restoredDraftWithoutNote = { ...draft, note: "", noteRequired: false };
  assert.equal(canRequestPostcard(restoredDraftWithoutNote), true);
  assert.equal((await submit(restoredDraftWithoutNote))?.kind, "conflict");
  assert.deepEqual(bodies, [requestBody, requestBody]);

  assert.equal((await submit({ ...draftWithRequiredNote, note }))?.kind, "accepted");
  assert.deepEqual(bodies, [requestBody, requestBody, { ...requestBody, note }]);
});

test("#129-S7 회원 한도와 전체 한도에서 서버 안내와 갱신된 남은 횟수를 보여 준다", async () => {
  for (const { message, remainingToday, limitNotice, showActions } of [
    {
      message: "엽서는 베타 기간에 하루 3장까지 만들 수 있어요.", remainingToday: 0,
      limitNotice: "오늘 내 한도를 모두 써서 더 만들 수 없어요", showActions: false,
    },
    {
      message: "오늘은 엽서를 더 만들 수 없어요. 내일 다시 시도해 주세요.", remainingToday: 2,
      limitNotice: "서비스 전체 한도가 차면 남은 횟수가 있어도 만들 수 없어요", showActions: true,
    },
    { message: "엽서 요청을 처리하지 못했어요.", remainingToday: null, showActions: true },
  ]) {
    let remaining: number | null = usage.remainingToday;
    const bodies: unknown[] = [];
    const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
      if (url === usagePath && init?.method === "GET") {
        if (remaining === null) return new Response(null, { status: 503 });
        return Response.json({ ...usage, remainingToday: remaining, usedToday: usage.dailyLimit - remaining });
      }
      assert.equal(`${init?.method} ${url}`, "POST /api/v1/postcards?petId=10");
      bodies.push(JSON.parse(String(init?.body)));
      if (remaining === 1) return Response.json({ postcardId: 2, status: "PROCESSING" }, { status: 202 });
      remaining = remainingToday;
      return Response.json({ code: "CONFLICT", message }, { status: 409 });
    } }));
    const getUsage = () => loadMailboxUsage("mailbox", owner.id, api);
    assert.equal((await getUsage())?.remainingLabel, "오늘 내 남은 횟수 2장");
    const submit = createPostcardSubmission(api, owner.id);
    let refreshedUsage: ReturnType<typeof loadMailboxUsage>;
    const draft = { source: card.source, ...confirmedPostcard, note: "낙엽" };
    const requestBody = { ...draft, consentVersion: postcardConsentBody.consentVersion };
    const result = await submit(draft, () => { refreshedUsage = getUsage(); });
    assert.equal(result?.kind, "conflict");
    assert.equal(result.message, message);
    assert.ok(refreshedUsage);
    const updatedUsage = await refreshedUsage.catch((cause: unknown) => {
      assert.ok(cause instanceof ApiError);
      assert.equal(cause.status, 503);
      return undefined;
    });
    if (remainingToday === null) {
      assert.equal(updatedUsage, undefined);
    } else {
      assert.deepEqual(updatedUsage, {
        showBeta: true, remainingToday, dailyLimit: usage.dailyLimit, remainingLabel: `오늘 내 남은 횟수 ${remainingToday}장`, limitNotice,
      }, message);
    }
    const remainingAfterConflict = updatedUsage?.remainingToday;
    assert.equal(canRetryPostcardRequest(remainingAfterConflict), showActions, message);
    const retryDraft = { ...draft, remainingAfterConflict };
    assert.equal(canRequestPostcard(retryDraft), showActions, message);
    const retry = await submit(retryDraft);
    assert.equal(retry?.kind, showActions ? "conflict" : undefined, message);
    assert.deepEqual(bodies, showActions ? [requestBody, requestBody] : [requestBody], message);

    if (remainingToday === 0) {
      const stillLimited = await getUsage();
      assert.equal(stillLimited?.remainingToday, 0);
      assert.equal(submit({ ...draft, remainingAfterConflict: stillLimited.remainingToday }), undefined);
      assert.deepEqual(bodies, [requestBody]);

      remaining = 1;
      const recheckedUsage = await getUsage();
      assert.equal(recheckedUsage?.remainingToday, 1);
      const recheckedDraft = { ...draft, remainingAfterConflict: recheckedUsage.remainingToday };
      assert.equal(canRequestPostcard(recheckedDraft), true);
      assert.deepEqual(await submit(recheckedDraft), { kind: "accepted", href: `${mailboxPath}/2` });
      assert.deepEqual(bodies, [requestBody, requestBody]);
    }
  }
});

test("#129-S7 실패한 엽서의 현재 일기와 답변을 채우고 동의와 연령 확인을 다시 받는다", async () => {
  const failed = { ...processing, status: "FAILED", note: "낙엽" } satisfies ServerPostcard;
  const diaryPhoto = "/api/v1/diaries/7/attachments/8/thumbnail?petId=10";
  const currentDiary = {
    ...diary(7, 1), content: "수정한 일기 글",
    attachments: [{
      assetId: 8, type: "IMAGE", mimeType: "image/png", available: true, thumbnailUrl: diaryPhoto,
      contentUrl: "/api/v1/diaries/7/attachments/8/content?petId=10", durationMs: null, sizeBytes: 12, width: 3, height: 4,
    }],
  } satisfies EntryDto;
  const currentAnswer = {
    ...answer(5, 1), petId: 10, promptId: 3, mode: "GARDEN", questionId: 2,
    author: { memberId: 1, displayName: "작성자" }, content: "수정한 답변 글",
    answeredAt: card.createdAt, updatedAt: card.createdAt, answeredDate: "2026-12-03", version: 2,
    attachments: [{
      assetId: 8, type: "IMAGE", available: true, thumbnailUrl: answerPhoto,
      contentUrl: "/api/v1/questions/answers/5/attachments/8/content?petId=10",
    }],
  };

  for (const { source, originalPath, original, question, photoUrl } of [
    { source: card.source, originalPath: "/api/v1/diaries/7?petId=10", original: currentDiary, photoUrl: diaryPhoto },
    {
      source: { kind: "QUESTION_ANSWER", id: 5 }, originalPath: "/api/v1/questions/answers/5?petId=10",
      original: currentAnswer, question: currentAnswer.question, photoUrl: answerPhoto,
    },
  ] as const) {
    const bodies: unknown[] = [];
    const http = createApiClient({ fetch: async (url, init) => {
      if (init?.method === "POST") {
        assert.equal(url, "/api/v1/postcards?petId=10");
        bodies.push(JSON.parse(String(init.body)));
        return Response.json({ postcardId: 29, status: "PROCESSING" }, { status: 202 });
      }
      if (url === detailPath) return Response.json({ ...failed, source });
      if (url === originalPath) return Response.json(original);
      throw new Error(`예상하지 않은 요청 ${init?.method} ${url}`);
    } });
    const api = createPostcardApi(http);
    const view = mailboxDetailView(failed, composePath);
    assert.equal(view.kind, "FAILED");
    const retryId = new URL(view.recreate.href, "https://pawmento.test").searchParams.get(retryPostcardParam);
    assert.ok(retryId);
    const restored = await restoreMailboxMemory({ api, diaryRead: createDiaryReadApi(http), questionRead: createQuestionReadApi(http) },
      owner.id, retryId, new AbortController().signal);
    assert.deepEqual(restored, {
      kind: "restored", thirdPartyConsent: false, overseasTransferConsent: false, adultConfirmed: false, note: "낙엽",
      memory: { kind: "memory", source, content: original.content, photoUrl, ...(question ? { question } : {}) },
    });
    assert.equal(restored.kind, "restored");
    const draft = {
      source: restored.memory.source, note: restored.note,
      thirdPartyConsent: restored.thirdPartyConsent, overseasTransferConsent: restored.overseasTransferConsent,
      adultConfirmed: restored.adultConfirmed,
    };
    const submit = createPostcardSubmission(api, owner.id);
    assert.equal(submit(draft), undefined);
    assert.equal(submit({ ...draft, thirdPartyConsent: true, overseasTransferConsent: true }), undefined);
    assert.deepEqual(bodies, []);

    assert.deepEqual(await submit({ ...draft, ...confirmedPostcard }), { kind: "accepted", href: `${mailboxPath}/29` });
    assert.deepEqual(bodies, [{ source, note: "낙엽", ...postcardConsentBody }]);
  }
});

test("#129-S7 [외부] 원본이 없으면 기억 뽑기를 안내하고 서버 오류는 오류로 표시한다", async () => {
  const controller = new AbortController();
  const serverMessage = "원본 저장소에 연결하지 못했어요.";
  for (const status of [404, 503]) {
    const posts: string[] = [];
    const http = createApiClient({ fetch: async (url, init) => {
      if (init?.method === "POST") posts.push(String(url));
      if (url === detailPath) return Response.json({ ...processing, status: "FAILED" });
      assert.equal(url, "/api/v1/diaries/7?petId=10");
      return Response.json({ message: serverMessage }, { status });
    } });
    const api = createPostcardApi(http);
    const restored = restoreMailboxMemory({ api, diaryRead: createDiaryReadApi(http), questionRead: createQuestionReadApi(http) },
      owner.id, "1", controller.signal);
    if (status === 404) {
      assert.deepEqual(await restored, { kind: "missing", message: "원본 기록이 없어요.", action: "기억 뽑기" });
    } else {
      await assert.rejects(restored, (cause: unknown) => {
        assert.deepEqual(mailboxRequestFailure(cause, "원본을 불러오지 못했어요."), { kind: "message", message: serverMessage });
        return true;
      });
    }
    assert.deepEqual(posts, [], `원본 조회 ${status}`);
  }
});

test("#129-S1 우체통과 작성 경로를 판정하고 서버 사용량을 표시 문구로 만든다", async () => {
  assert.equal(mailboxRoute(mailboxPath, owner.id), "mailbox");
  assert.equal(mailboxRoute(`${mailboxPath}/1`, owner.id), "mailbox");
  assert.equal(mailboxRoute(composePath, owner.id), "compose");
  assert.equal(mailboxRoute(`${mailboxPath}/new`, owner.id), "compose");
  assert.equal(mailboxRoute(mailboxPath, "11"), null);
  assert.equal(mailboxRoute(`${mailboxPath}-other`, owner.id), null);

  let beta = true;
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(String(url), usagePath);
    assert.equal(init?.method, "GET");
    assert.equal(init?.credentials, "include");
    return Response.json({ ...usage, beta });
  } }));
  const access = mailboxAccess(owner).kind;
  assert.deepEqual(await loadMailboxUsage(access, owner.id, api), {
    showBeta: true,
    remainingToday: 2,
    dailyLimit: usage.dailyLimit,
    remainingLabel: "오늘 내 남은 횟수 2장",
    limitNotice: "서비스 전체 한도가 차면 남은 횟수가 있어도 만들 수 없어요",
  });
  beta = false;
  assert.equal((await loadMailboxUsage(access, owner.id, api))?.showBeta, false);
});

test("#129-S1 엽서 API는 서버 필드와 HTTP 오류를 보존한다", async () => {
  const input = { source: card.source, note: "공원 벤치", ...postcardConsentBody };
  const created = { postcardId: 1, status: "PROCESSING" };
  const forbidden = { code: "DENIED", message: "사용량을 확인할 수 없어요." };
  let usageStatus: 401 | 403 = 403;
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.credentials, "include");
    switch (`${init?.method} ${url}`) {
      case "GET /api/v1/postcards/1?petId=10": return Response.json(card);
      case "POST /api/v1/postcards?petId=10":
        assert.deepEqual(JSON.parse(String(init?.body)), input);
        return Response.json(created, { status: 202 });
      case `GET ${usagePath}`:
        return usageStatus === 401 ? new Response(null, { status: 401 }) : Response.json(forbidden, { status: 403 });
      default: throw new Error(`예상하지 않은 요청 ${init?.method} ${url}`);
    }
  } }));
  assert.deepEqual(await api.get(owner.id, 1), card);
  assert.deepEqual(await api.request(owner.id, input), created);
  for (const [status, expected] of [
    [403, { kind: "message", message: forbidden.message }],
    [401, { kind: "session-lost" }],
  ] as const) {
    usageStatus = status;
    const request = loadMailboxUsage(mailboxAccess(owner).kind, owner.id, api);
    assert.ok(request);
    await assert.rejects(request, (cause: unknown) => {
      assert.ok(cause instanceof ApiError);
      assert.equal(cause.status, status);
      assert.equal(cause.code, status === 401 ? "UNKNOWN" : forbidden.code);
      assert.deepEqual(mailboxUsageFailure(cause), expected);
      return true;
    });
  }
  assert.deepEqual(mailboxUsageFailure(new Error("연결이 끊겼어요.")), {
    kind: "message", message: "엽서 남은 횟수를 불러오지 못했어요.",
  });
});

test("#129-S8 더 보기는 서버 커서로 다음 페이지를 이어 붙이고 마지막 페이지에서 사라진다", async () => {
  const firstIds = Array.from({ length: 20 }, (_, index) => 24 - index);
  const lastIds = [4, 3, 2, 1];
  const cards = (ids: number[]) => ids.map((postcardId) => ({ ...card, postcardId }));
  const requests: string[] = [];
  const path = "/api/v1/postcards?petId=10&size=20";
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    requests.push(`${init?.method} ${url}`);
    if (String(url) === path) return Response.json({ items: cards(firstIds), nextCursor: 5 });
    if (String(url) === `${path}&cursor=5`) return Response.json({ items: cards(lastIds), nextCursor: null });
    throw new Error(`예상하지 않은 요청 ${init?.method} ${url}`);
  } }));

  const first = appendMailboxPage(undefined, await api.list({ petId: owner.id }));
  const cursor = mailboxNextCursor(first);
  assert.equal(cursor, 5);
  const last = appendMailboxPage(first, await api.list({ petId: owner.id, cursor }));

  assert.deepEqual(requests, [`GET ${path}`, `GET ${path}&cursor=5`]);
  assert.deepEqual(last.items.map((item) => item.postcardId), [...firstIds, ...lastIds]);
  assert.equal(mailboxNextCursor(last), undefined);
});

test("#129-S8 삭제를 취소하면 요청이 없고 확인 후 204를 받으면 엽서가 목록에서 빠진다", async () => {
  const page = { items: [{ ...card, postcardId: 2 }, card], nextCursor: 5 };
  const requests: string[] = [];
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    requests.push(`${init?.method} ${url}`);
    assert.equal(init?.credentials, "include");
    return new Response(null, { status: 204 });
  } }));

  assert.equal(await removeConfirmedPostcard(api, owner.id, card.postcardId, false), false);
  assert.deepEqual(requests, []);

  const removed = await removeConfirmedPostcard(api, owner.id, card.postcardId, true);
  assert.deepEqual(requests, ["DELETE /api/v1/postcards/1?petId=10"]);
  assert.ok(removed);
  const updated = removeFromMailbox(page, card.postcardId);
  assert.deepEqual(updated?.items.map((item) => item.postcardId), [2]);
  assert.equal(updated?.nextCursor, page.nextCursor);
});

test("#129-S8 [외부] 삭제 실패 뒤 재조회 결과에 따라 성공하거나 오류를 전달한다", async () => {
  const notFound = new ApiError(404, "UNKNOWN", "엽서를 찾을 수 없어요.");
  const networkError = new TypeError("연결이 끊겼어요.");
  let removeError: Error = networkError;
  let lookupResult: ServerPostcard | Error = notFound;
  let lookups = 0;
  const api: Pick<PostcardApi, "remove" | "get"> = {
    async remove() { throw removeError; },
    async get(petId, postcardId) {
      assert.equal(petId, owner.id);
      assert.equal(postcardId, card.postcardId);
      lookups += 1;
      if (lookupResult instanceof Error) throw lookupResult;
      return lookupResult;
    },
  };
  const remove = () => removeConfirmedPostcard(api, owner.id, card.postcardId, true);

  assert.equal(await remove(), true);
  removeError = notFound;
  assert.equal(await remove(), true);

  lookupResult = card;
  await assert.rejects(remove, (cause) => cause === removeError);
  lookupResult = new ApiError(503, "UNKNOWN", "엽서를 불러오지 못했어요.");
  await assert.rejects(remove, (cause) => cause === removeError);
  assert.equal(lookups, 4);

  const unauthorized = new ApiError(401, "UNKNOWN", "로그인이 필요합니다.");
  removeError = networkError;
  lookupResult = unauthorized;
  await assert.rejects(remove, (cause) => cause === unauthorized);
  assert.equal(lookups, 5);

  removeError = unauthorized;
  lookupResult = notFound;
  await assert.rejects(remove, (cause) => cause === removeError);
  assert.equal(lookups, 5);
});

test("#129-S9 서버 엽서 파일은 받은 그림을 data URL로 담고 데모 문구가 없다", () => {
  const image = "data:image/png;base64,YXJ0";
  const html = postcardHtml({
    variant: "server",
    title: "낙엽 <script>alert(1)</script>",
    text: card.text,
    date: "2026-12-03",
    petName: "보리",
    image: { dataUrl: image },
    background: "data:image/png;base64,YmFja2dyb3VuZA==",
    font: "data:font/woff2;base64,Zm9udA==",
    license: "Pretendard 글꼴 사용권",
  });

  assert.ok(html.includes(`<div class="art server-art"><div class="painting"><img src="${image}" alt="완성된 엽서 그림"/>`));
  assert.match(html, /\.art\.server-art\{[^}]*aspect-ratio:3\/2/);
  assert.ok(html.includes("<h2>낙엽 &lt;script&gt;alert(1)&lt;/script&gt;</h2>"));
  assert.ok(html.includes(`<p>${card.text}</p>`));
  assert.ok(html.includes("2026-12-03 · PawMento"));
  assert.ok(html.includes('<p class="note">인쇄할 때 배경 그래픽을 켜면'));
  assert.ok(html.includes("포함된 Pretendard 글꼴 사용권"));
  assert.doesNotMatch(html, /실시간 AI 생성 아님|이전 방식의 사진 엽서|샘플|<script>/);
  assert.match(html, /\.art\{[^}]*grid-template-rows:minmax\(0,1fr\)[^}]*overflow:hidden/);
  assert.match(html, /@media print\{[\s\S]*?\.front\{break-after:page\}/);
  assert.doesNotMatch(html, /article\{[^}]*break-after:page/);
  assert.match(html, /@media print\{[\s\S]*?\.back\{[^}]*padding-block:24px/);
});

test("#129-S2 가족과 정원 모드가 아닌 아이는 안내 대상이고 엽서 요청을 보내지 않는다", async () => {
  const requests: string[] = [];
  const api = createPostcardApi(createApiClient({ fetch: async (url) => {
    requests.push(String(url));
    return Response.json(usage);
  } }));
  const family = mailboxAccess({ ...owner, accessRole: "FAMILY" });
  assert.deepEqual(family, { kind: "family", notice: "엽서는 아이의 보호자만 만들 수 있어요." });
  assert.equal(await loadMailboxUsage(family.kind, owner.id, api), undefined);

  const active = mailboxAccess({ ...owner, mode: "ACTIVE" });
  assert.deepEqual(active, { kind: "active", notice: "우체통은 정원에서 이용해요" });
  assert.equal(await loadMailboxUsage(active.kind, owner.id, api), undefined);
  assert.deepEqual(requests, []);
});
