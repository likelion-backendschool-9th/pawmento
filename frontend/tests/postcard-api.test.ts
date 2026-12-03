import assert from "node:assert/strict";
import test from "node:test";
import { createPostcardApi, mailboxUsageFailure, removeConfirmedPostcard, type PostcardApi, type ServerPostcard } from "../features/postcard/api/postcardApi.ts";
import { postcardHtml } from "../features/postcard/utils/downloadPostcard.ts";
import { appendMailboxPage, loadMailboxUsage, mailboxAccess, mailboxNextCursor, mailboxRoute, removeFromMailbox } from "../features/postcard/utils/mailboxView.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";

const mailboxPath = "/pets/10/garden/mailbox";
const composePath = "/pets/10/garden/postcards/new";
const usagePath = "/api/v1/postcards/usage?petId=10";
const usage = { beta: true, dailyLimit: 3, usedToday: 1, remainingToday: 2 };
const owner = { id: "10", mode: "GARDEN", accessRole: "OWNER" } as const;
const card: ServerPostcard = {
  postcardId: 1, petId: 10, source: { kind: "DIARY", id: 7 }, status: "COMPLETED",
  title: "낙엽", text: "함께 걷던 날", note: "공원 벤치", errorMessage: null,
  imageUrl: "/api/v1/postcards/1/image?petId=10", createdAt: "2026-12-03T00:00:00Z", completedAt: "2026-12-03T00:01:00Z",
};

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
    remainingLabel: "오늘 내 남은 횟수 2장",
    limitNotice: "서비스 전체 한도가 차면 남은 횟수가 있어도 만들 수 없어요",
  });
  beta = false;
  assert.equal((await loadMailboxUsage(access, owner.id, api))?.showBeta, false);
});

test("#129-S1 엽서 API는 서버 필드와 HTTP 오류를 보존한다", async () => {
  const input = { source: { kind: "DIARY", id: 7 }, note: "공원 벤치", consent: true } as const;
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
});

test("#574-S1 내려받은 엽서는 그림을 앞면 영역에 맞추고 인쇄할 때 앞뒷면을 나눈다", () => {
  const html = postcardHtml({
    variant: "demo-artwork",
    title: card.title,
    text: card.text,
    date: "2026-12-03",
    petName: "보리",
    image: { dataUrl: "data:image/png;base64,YXJ0" },
    background: "",
    font: "",
    license: "",
  });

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
