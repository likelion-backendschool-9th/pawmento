import assert from "node:assert/strict";
import test from "node:test";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { consumeSocialLink, consumeSocialLogin, rememberSocialLinkResult, startSocialLink, startSocialLogin, takeSocialLinkResult } from "../features/member/oauth.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

// 시나리오는 docs/member/social-account-link-screen.md(#927)에 있다

type Call = { method: string; path: string; body: string | null; contentType: string | null };
function server(reply: (call: Call) => Response) {
  const calls: Call[] = [];
  const member = createMemberApi(createApiClient({
    fetch: async (url, init) => {
      const call = { method: init?.method ?? "GET", path: String(url), body: init?.body ? String(init.body) : null, contentType: new Headers(init?.headers).get("Content-Type") };
      calls.push(call);
      return reply(call);
    },
  }));
  return { member, calls };
}

function memoryStorage() {
  const values = new Map<string, string>();
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => void values.set(key, value),
    removeItem: (key: string) => void values.delete(key),
  };
}

const ACCOUNTS = { hasPassword: true, socialAccounts: [{ provider: "GOOGLE", linkedAt: "2026-12-07T09:00:00Z" }] };

test("#927-S1 로그인 방법 목록은 비밀번호 여부와 연결된 제공자를 화면 이름(소문자)으로 준다", async () => {
  const { member, calls } = server(() => Response.json(ACCOUNTS));
  assert.deepEqual(await member.socialAccounts(), { hasPassword: true, linked: ["google"] });
  assert.deepEqual([calls[0].method, calls[0].path], ["GET", "/api/v1/members/me/social-accounts"]);
});

test("#927-S2 연결은 서버가 준 state로 로그인과 같은 콜백 주소의 인가 주소를 만들고, 콜백은 연결 요청으로 로그인과 구분해 code·state·redirectUri를 연결 API에 넘긴다", async () => {
  const { member, calls } = server((call) => call.path.endsWith("/link-state") ? Response.json({ state: "server-state" }) : Response.json(ACCOUNTS));
  const storage = memoryStorage();

  const state = await member.startSocialLink("google");
  assert.deepEqual([calls[0].method, calls[0].path, calls[0].contentType], ["POST", "/api/v1/members/me/social-accounts/google/link-state", "application/json"]);
  const url = new URL(startSocialLink({ provider: "google", clientId: "google-key", origin: "http://localhost:3000", state, storage }));
  assert.equal(url.searchParams.get("state"), "server-state", "화면이 만든 값이 아니라 서버 state");
  assert.equal(url.searchParams.get("redirect_uri"), "http://localhost:3000/auth/callback/google", "로그인과 같은 콜백 주소");

  // 콜백: 연결 요청이 있으면 연결이고, 한 번 꺼내면 지워진다. 로그인 요청은 건드리지 않는다
  assert.equal(consumeSocialLink({ provider: "google", state: "server-state", storage }), "link");
  assert.equal(consumeSocialLink({ provider: "google", state: "server-state", storage }), null, "다시 오면 로그인 콜백으로 본다");
  assert.equal(consumeSocialLogin({ provider: "google", state: "server-state", storage }), null);

  const linked = await member.linkSocial("google", { code: "c-1", state, redirectUri: "http://localhost:3000/auth/callback/google" });
  assert.deepEqual(linked.linked, ["google"]);
  assert.deepEqual([calls[1].method, calls[1].path, JSON.parse(calls[1].body!)], ["POST", "/api/v1/members/me/social-accounts/google",
    { code: "c-1", state: "server-state", redirectUri: "http://localhost:3000/auth/callback/google" }]);

  // 다른 제공자나 다른 state로 돌아오면 연결하지 않고 다시 연결하라고 한다
  startSocialLink({ provider: "kakao", clientId: "kakao-key", origin: "http://localhost:3000", state: "k-1", storage });
  assert.equal(consumeSocialLink({ provider: "kakao", state: "other", storage }), "mismatch");

  // 결과 문구는 내 계정 설정이 한 번만 꺼낸다
  rememberSocialLinkResult(storage, "구글 계정을 연결했어요.");
  assert.equal(takeSocialLinkResult(storage), "구글 계정을 연결했어요.");
  assert.equal(takeSocialLinkResult(storage), null);
});

test("#927-S2 [경계] 연결을 제공자 화면에서 그만둔 탭에서 다시 소셜 로그인을 하면 로그인으로 처리하고, 로그인을 그만두고 연결을 시작하면 연결로 처리한다 (#949 리뷰)", () => {
  const storage = memoryStorage();
  const origin = "http://localhost:3000";
  // 연결을 시작했다가 콜백 없이 뒤로 가기로 나갔다
  startSocialLink({ provider: "google", clientId: "google-key", origin, state: "link-state", storage });
  startSocialLogin({ provider: "google", clientId: "google-key", origin, returnTo: "/home", storage, createState: () => "login-state" });
  assert.equal(consumeSocialLink({ provider: "google", state: "login-state", storage }), null, "남은 연결 요청은 로그인 시작 때 지워진다");
  assert.deepEqual(consumeSocialLogin({ provider: "google", state: "login-state", storage }), { returnTo: "/home" });

  // 반대로 로그인을 그만두고 연결을 시작하면 그 콜백은 연결이다
  startSocialLogin({ provider: "kakao", clientId: "kakao-key", origin, returnTo: "/home", storage, createState: () => "login-2" });
  startSocialLink({ provider: "kakao", clientId: "kakao-key", origin, state: "link-2", storage });
  assert.equal(consumeSocialLink({ provider: "kakao", state: "link-2", storage }), "link");
  assert.equal(consumeSocialLogin({ provider: "kakao", state: "link-2", storage }), null, "남은 로그인 요청은 연결 시작 때 지워진다");
});

test("#927-S2 제공자 거절(401)과 연결 요청 확인 실패(403)는 로그인 만료가 아니라 다시 연결하라는 안내다", async () => {
  for (const status of [401, 403]) {
    const { member } = server(() => Response.json({ code: status === 401 ? "UNAUTHORIZED" : "FORBIDDEN", message: "서버 문구" }, { status }));
    const failure = await member.linkSocial("kakao", { code: "c", state: "s", redirectUri: "r" }).then(() => null, (cause: unknown) => cause);
    assert.ok(failure instanceof ApplicationError);
    assert.deepEqual([failure.code, failure.message], ["SOCIAL_LINK_RETRY", "연결하지 못했어요. 다시 연결해 주세요."], `status ${status}`);
  }
});

test("#927-S3 연결 해제는 JSON 형식의 빈 본문으로 DELETE를 보내고, 마지막 로그인 방법(409)이면 서버 문구로 실패한다", async () => {
  const ok = server(() => new Response(null, { status: 204 }));
  await ok.member.unlinkSocial("google");
  assert.deepEqual([ok.calls[0].method, ok.calls[0].path, ok.calls[0].body, ok.calls[0].contentType],
    ["DELETE", "/api/v1/members/me/social-accounts/google", "{}", "application/json"]);

  const last = server(() => Response.json({ code: "CONFLICT", message: "마지막 로그인 방법은 해제할 수 없어요. 다른 소셜 계정을 먼저 연결해 주세요." }, { status: 409 }));
  await assert.rejects(last.member.unlinkSocial("google"), { message: "마지막 로그인 방법은 해제할 수 없어요. 다른 소셜 계정을 먼저 연결해 주세요." });
});

test("#927-S4 다른 회원에 이미 연결된 계정(409)은 서버 문구를 그대로 보여 준다", async () => {
  const message = "이미 다른 계정에 연결된 소셜 계정이거나, 같은 종류의 계정이 이미 연결돼 있어요.";
  const { member } = server(() => Response.json({ code: "CONFLICT", message }, { status: 409 }));
  await assert.rejects(member.linkSocial("google", { code: "c", state: "s", redirectUri: "r" }), { message });
});
