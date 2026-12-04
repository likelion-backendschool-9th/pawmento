import assert from "node:assert/strict";
import test from "node:test";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { locationConsentVersion, type ConsentPolicy } from "../features/member/consent.ts";
import { createWalkApi } from "../features/map/api/walkApi.ts";
import type { Account } from "../features/member/types/account.ts";
import { createSessionEntry } from "../features/member/utils/sessionEntry.ts";
import { emptyWorkspace } from "../features/shell/types/workspace.ts";

// 시나리오는 docs/member/signup-consent.md의 #506-S13·S14·S15(작업 순서 8-2)에 있다.
// 산책 화면의 동의 시트 흐름은 [직접] 확인이라, 화면이 쓰는 API 요청·계정 변환·오류 코드만 여기서 확인한다

type Call = { url: string; method?: string; body?: string };

function server(respond: (call: Call) => Response) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      const call = { url: String(url), method: options?.method, body: options?.body ? String(options.body) : undefined };
      calls.push(call);
      return respond(call);
    },
  });
  return { http, calls };
}

const MEMBER = { id: 7, email: "a@example.com", nickname: "보리 보호자", tag: "0427", role: "USER" };

// 묶음 버전(3)과 위치정보 항목 버전(2)을 일부러 다르게 둔다. 섞어 보내면 테스트가 실패한다
const POLICY: ConsentPolicy = {
  version: 3,
  items: [
    { item: "TERMS_OF_SERVICE", version: 3, required: true, path: "/terms/service" },
    { item: "LOCATION", version: 2, required: false, path: "/terms/location" },
  ],
};

const consentRequired = () =>
  Response.json({ code: "LOCATION_CONSENT_REQUIRED", message: "위치정보 이용약관에 동의해야 쓸 수 있어요." }, { status: 403 });

test("#506-S13 회원 정보의 locationConsentRequired가 true면 계정에 표시되고, false면 계정에 칸을 만들지 않는다", async () => {
  let required = true;
  const { http } = server(() => Response.json({ ...MEMBER, locationConsentRequired: required }));
  const api = createMemberApi(http);

  assert.equal((await api.current())?.locationConsentRequired, true);

  required = false;
  // 계정을 통째로 비교하는 곳과 어긋나지 않게 false는 칸을 만들지 않는다 (#446)
  assert.deepEqual(await api.current(), { id: "7", email: "a@example.com", nickname: "보리 보호자", tag: "0427", role: "USER" });
});

test("#506-S14 위치정보 동의는 정책을 읽어 묶음 버전이 아니라 LOCATION 항목 버전을 보낸다", async () => {
  const { http, calls } = server((call) => (call.method === "POST" ? new Response(null, { status: 204 }) : Response.json(POLICY)));

  await createMemberApi(http).agreeLocationConsent();

  assert.deepEqual(
    calls.map(({ method, url, body }) => [method ?? "GET", url, body]),
    [
      ["GET", "/api/v1/consents/policy", undefined],
      ["POST", "/api/v1/members/me/consents/location", "{\"version\":2}"],
    ],
  );
  assert.equal(locationConsentVersion(POLICY), 2);
});

test("#506-S14 정책에 위치정보 항목이 없으면 동의를 보내지 않고 오류를 알린다", async () => {
  const { http, calls } = server(() => Response.json({ version: 3, items: [POLICY.items[0]] }));

  await assert.rejects(
    createMemberApi(http).agreeLocationConsent(),
    (error: unknown) => error instanceof ApplicationError && error.code === "LOCATION_CONSENT_UNAVAILABLE",
  );
  assert.equal(calls.filter((call) => call.method === "POST").length, 0);
});

test("#506-S15 산책 시작과 좌표 보내기가 403 LOCATION_CONSENT_REQUIRED면 HTTP 상태 없는 앱 오류와 산책 안내 문구로 바꾼다", async () => {
  const { http } = server(consentRequired);
  const walks = createWalkApi(http);
  // 화면은 code만 보고 동의 시트를 띄운다. HTTP 오류(ApiError)를 그대로 넘기지 않는다 (#52-S4)
  const isConsentError = (error: unknown) =>
    error instanceof ApplicationError &&
    !(error instanceof ApiError) &&
    error.code === "LOCATION_CONSENT_REQUIRED" &&
    error.message === "위치정보 이용약관에 동의해야 산책을 기록할 수 있어요.";

  await assert.rejects(walks.start("3"), isConsentError);
  await assert.rejects(
    walks.addPoints("11", [{ latitude: 37.5, longitude: 127.0, recordedAt: "2026-12-04T01:00:00Z" }]),
    isConsentError,
  );

  // 다른 403(권한 없음)은 동의 시트로 바꾸지 않는다
  const { http: forbidden } = server(() => Response.json({ code: "FORBIDDEN", message: "접근 권한이 없어요." }, { status: 403 }));
  await assert.rejects(
    createWalkApi(forbidden).start("3"),
    (error: unknown) => error instanceof ApiError && error.status === 403 && error.code === "FORBIDDEN",
  );
});

test("#506-S15 동의한 뒤 계정만 다시 읽고 세션을 다시 시작하지 않아, 산책 화면이 다시 마운트되지 않는다", async () => {
  let current: Account = { id: "7", email: "a@example.com", nickname: "보리 보호자", locationConsentRequired: true };
  const entry = createSessionEntry({
    auth: { current: async () => current, sessionSource: () => "http", signOut: async () => {} },
    life: { registerMember: async () => ({ status: "ACTIVE" }) },
    workspace: { load: async () => emptyWorkspace() },
  });
  await entry.restore();
  const before = entry.getSnapshot();
  const published: boolean[] = [];
  entry.subscribe(() => published.push(entry.getSnapshot().sessionReady));

  current = { id: "7", email: "a@example.com", nickname: "보리 보호자" };
  await entry.reloadAccount();

  const after = entry.getSnapshot();
  assert.equal(after.account?.locationConsentRequired, undefined);
  // 세대가 그대로이고 로딩 상태(sessionReady: false)를 한 번도 게시하지 않는다. 그래서 보호 화면이 로딩으로 바뀌지 않는다 (#629 리뷰)
  assert.equal(after.sessionGeneration, before.sessionGeneration);
  assert.deepEqual(published, [true]);
});
