import assert from "node:assert/strict";
import test from "node:test";
import { callbackUri, consumeSocialLogin, startSocialLogin } from "../features/member/oauth.ts";

function memoryStorage() {
  const values = new Map<string, string>();
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => void values.set(key, value),
    removeItem: (key: string) => void values.delete(key),
    size: () => values.size,
  };
}

const origin = "http://localhost:3000";

test("카카오 인가 주소에 client_id·콜백 주소·state를 싣는다", () => {
  const storage = memoryStorage();
  const url = new URL(startSocialLogin({
    provider: "kakao", clientId: "kakao-key", origin, returnTo: "/pets", storage, createState: () => "s-1",
  }));

  assert.equal(url.origin + url.pathname, "https://kauth.kakao.com/oauth/authorize");
  assert.equal(url.searchParams.get("response_type"), "code");
  assert.equal(url.searchParams.get("client_id"), "kakao-key");
  assert.equal(url.searchParams.get("redirect_uri"), "http://localhost:3000/auth/callback/kakao");
  assert.equal(url.searchParams.get("state"), "s-1");
  assert.equal(url.searchParams.get("scope"), null);
});

test("구글 인가 주소에는 openid email profile 범위를 싣는다", () => {
  const url = new URL(startSocialLogin({
    provider: "google", clientId: "google-key", origin, returnTo: "/home", storage: memoryStorage(), createState: () => "s-2",
  }));

  assert.equal(url.origin + url.pathname, "https://accounts.google.com/o/oauth2/v2/auth");
  assert.equal(url.searchParams.get("scope"), "openid email profile");
  assert.equal(url.searchParams.get("redirect_uri"), callbackUri(origin, "google"));
});

test("저장한 state와 같으면 returnTo를 돌려주고, 한 번 쓰면 다시 쓸 수 없다", () => {
  const storage = memoryStorage();
  startSocialLogin({ provider: "kakao", clientId: "k", origin, returnTo: "/pets", storage, createState: () => "s-1" });

  assert.deepEqual(consumeSocialLogin({ provider: "kakao", state: "s-1", storage }), { returnTo: "/pets" });
  assert.equal(consumeSocialLogin({ provider: "kakao", state: "s-1", storage }), null);
});

test("state가 없거나 다르거나 제공자가 다르면 막고, 저장한 값도 지운다", () => {
  for (const [provider, state] of [["kakao", null], ["kakao", "other"], ["google", "s-1"]] as const) {
    const storage = memoryStorage();
    startSocialLogin({ provider: "kakao", clientId: "k", origin, returnTo: "/home", storage, createState: () => "s-1" });

    assert.equal(consumeSocialLogin({ provider, state, storage }), null);
    assert.equal(storage.size(), 0);
  }
});

test("이 탭에서 시작한 적이 없으면(다른 사람이 보낸 링크) 막는다", () => {
  assert.equal(consumeSocialLogin({ provider: "kakao", state: "attacker-state", storage: memoryStorage() }), null);
});
