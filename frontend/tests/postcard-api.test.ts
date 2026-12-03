import assert from "node:assert/strict";
import test from "node:test";
import { createPostcardApi, mailboxUsageFailure } from "../features/postcard/api/postcardApi.ts";
import { loadMailboxUsage, mailboxAccess, mailboxRoute } from "../features/postcard/utils/mailboxView.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";

const mailboxPath = "/pets/10/garden/mailbox";
const composePath = "/pets/10/garden/postcards/new";
const usagePath = "/api/v1/postcards/usage?petId=10";
const usage = { beta: true, dailyLimit: 3, usedToday: 1, remainingToday: 2 };
const owner = { id: "10", mode: "GARDEN", accessRole: "OWNER" } as const;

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
  const card = {
    postcardId: 1, petId: 10, source: { kind: "DIARY", id: 7 }, status: "COMPLETED",
    title: "낙엽", text: "함께 걷던 날", note: "공원 벤치", errorMessage: null,
    imageUrl: "/api/v1/postcards/1/image?petId=10", createdAt: "2026-12-03T00:00:00Z", completedAt: "2026-12-03T00:01:00Z",
  };
  const input = { source: { kind: "DIARY", id: 7 }, note: "공원 벤치", consent: true } as const;
  const page = { items: [card], nextCursor: 5 };
  const created = { postcardId: 1, status: "PROCESSING" };
  const forbidden = { code: "DENIED", message: "사용량을 확인할 수 없어요." };
  let usageStatus: 401 | 403 = 403;
  const api = createPostcardApi(createApiClient({ fetch: async (url, init) => {
    assert.equal(init?.credentials, "include");
    switch (`${init?.method} ${url}`) {
      case "GET /api/v1/postcards?petId=10&size=20&cursor=5": return Response.json(page);
      case "GET /api/v1/postcards/1?petId=10": return Response.json(card);
      case "POST /api/v1/postcards?petId=10":
        assert.deepEqual(JSON.parse(String(init?.body)), input);
        return Response.json(created, { status: 202 });
      case "DELETE /api/v1/postcards/1?petId=10": return new Response(null, { status: 204 });
      case `GET ${usagePath}`:
        return usageStatus === 401 ? new Response(null, { status: 401 }) : Response.json(forbidden, { status: 403 });
      default: throw new Error(`예상하지 않은 요청 ${init?.method} ${url}`);
    }
  } }));
  assert.deepEqual(await api.list({ petId: owner.id, cursor: 5 }), page);
  assert.deepEqual(await api.get(owner.id, 1), card);
  assert.deepEqual(await api.request(owner.id, input), created);
  assert.equal(await api.remove(owner.id, 1), undefined);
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
