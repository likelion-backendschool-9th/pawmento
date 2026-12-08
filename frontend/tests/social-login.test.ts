import assert from "node:assert/strict";
import test from "node:test";
import { callbackUri, consumeSocialLogin, destinationAfterSocialLogin, rememberSocialLoginError, startSocialLogin, takeSocialLoginError } from "../features/member/oauth.ts";
import { createMemberSession } from "../features/member/session.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";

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

test("#339-S1 카카오 인가 주소에 client_id·콜백 주소·state를 싣는다", () => {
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

test("#339-S4 구글 인가 주소에는 openid email profile 범위를 싣는다", () => {
  const url = new URL(startSocialLogin({
    provider: "google", clientId: "google-key", origin, returnTo: "/home", storage: memoryStorage(), createState: () => "s-2",
  }));

  assert.equal(url.origin + url.pathname, "https://accounts.google.com/o/oauth2/v2/auth");
  assert.equal(url.searchParams.get("scope"), "openid email profile");
  assert.equal(url.searchParams.get("redirect_uri"), callbackUri(origin, "google"));
  // 하드 삭제 때 구글 연결을 끊을 refresh 토큰을 받으려면 offline이 필요하다 (#155-S28)
  assert.equal(url.searchParams.get("access_type"), "offline");
});

test("#339-S5 저장한 state와 같으면 returnTo를 돌려주고, 한 번 쓰면 다시 쓸 수 없다", () => {
  const storage = memoryStorage();
  startSocialLogin({ provider: "kakao", clientId: "k", origin, returnTo: "/pets", storage, createState: () => "s-1" });

  assert.deepEqual(consumeSocialLogin({ provider: "kakao", state: "s-1", storage }), { returnTo: "/pets" });
  assert.equal(consumeSocialLogin({ provider: "kakao", state: "s-1", storage }), null);
});

test("#339-S5 state가 없거나 다르거나, 제공자가 다르거나, 이 탭에서 시작하지 않았으면 막고 저장한 값도 지운다", () => {
  const cases = [
    { provider: "kakao", state: null, started: true },
    { provider: "kakao", state: "other", started: true },
    { provider: "google", state: "s-1", started: true },
    // 다른 사람이 보낸 링크: 이 탭에는 저장한 state가 없다
    { provider: "kakao", state: "attacker-state", started: false },
  ] as const;
  for (const { provider, state, started } of cases) {
    const storage = memoryStorage();
    if (started) startSocialLogin({ provider: "kakao", clientId: "k", origin, returnTo: "/home", storage, createState: () => "s-1" });

    const label = `provider=${provider} state=${state} started=${started}`;
    assert.equal(consumeSocialLogin({ provider, state, storage }), null, label);
    assert.equal(storage.size(), 0, label);
  }
});

type Call = { url: string; method?: string; body?: unknown };

function server(respond: () => Response) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      calls.push({
        url: String(url),
        method: options?.method,
        body: options?.body ? JSON.parse(String(options.body)) : undefined,
      });
      return respond();
    },
  });
  return { http, calls };
}

const CALLBACK = { code: "kakao-code", state: "s-1", redirectUri: "http://localhost:3000/auth/callback/kakao" };

test("#339-S2 인가 코드·state·콜백 주소를 제공자 경로로 보내고, 로그인하면 출처는 http다", async () => {
  const { http, calls } = server(() => Response.json({ id: 7, email: "choco@test.com", nickname: "초코", role: "USER" }));
  const auth = createMemberSession(http, new DemoAuthRepository());

  const account = await auth.signInSocial("kakao", CALLBACK);

  assert.deepEqual(calls, [{ url: "/api/v1/auth/oauth/kakao", method: "POST", body: CALLBACK }]);
  assert.deepEqual(account, { id: "7", email: "choco@test.com", nickname: "초코", role: "USER" });
  assert.equal(auth.sessionSource(), "http");
});

test("#339-S6 다른 방법으로 가입된 이메일(409)은 서버 문구를 그대로 전달하고 로그인 상태가 되지 않는다", async () => {
  const { http } = server(() => Response.json({ code: "CONFLICT", message: "이미 다른 방법으로 가입된 이메일입니다. 처음 가입한 방법으로 로그인한 뒤 내 계정 설정에서 소셜 계정을 연결해 주세요." }, { status: 409 }));
  const auth = createMemberSession(http, new DemoAuthRepository());

  await assert.rejects(auth.signInSocial("google", { ...CALLBACK, redirectUri: "http://localhost:3000/auth/callback/google" }), {
    status: 409,
    message: "이미 다른 방법으로 가입된 이메일입니다. 처음 가입한 방법으로 로그인한 뒤 내 계정 설정에서 소셜 계정을 연결해 주세요.",
  });
  assert.equal(auth.sessionSource(), null);
});

test("#440-S2 콜백에서 적어 둔 실패 문구는 로그인 화면이 한 번 꺼내면 지워져 새로고침해도 다시 나오지 않는다", () => {
  const storage = memoryStorage();
  startSocialLogin({ provider: "kakao", clientId: "k", origin, returnTo: "/home", storage, createState: () => "s-1" });

  rememberSocialLoginError(storage, "이미 다른 방법으로 가입된 이메일입니다. 처음 가입한 방법으로 로그인한 뒤 내 계정 설정에서 소셜 계정을 연결해 주세요.");

  assert.equal(takeSocialLoginError(storage), "이미 다른 방법으로 가입된 이메일입니다. 처음 가입한 방법으로 로그인한 뒤 내 계정 설정에서 소셜 계정을 연결해 주세요.");
  assert.equal(takeSocialLoginError(storage), null);
  // state 저장 칸과 섞이지 않는다
  assert.deepEqual(consumeSocialLogin({ provider: "kakao", state: "s-1", storage }), { returnTo: "/home" });
});

test("#442-S1 소셜 로그인 뒤 볼 수 있는 반려동물이 없으면 등록 화면이 아니라 첫 선택으로 보낸다 (고침 #626: 두 선택에서 시작)", async () => {
  assert.equal(await destinationAfterSocialLogin(async () => [], "/home"), "/welcome");
});

test("#442-S2 소유했거나 가족으로 참여한 반려동물이 있으면 원래 가려던 곳으로 보낸다", async () => {
  // S3(가족으로만 참여한 회원)은 이 함수가 아니라, 콜백 화면이 가족 반려동물까지 돌려주는
  // GET /pets/accessible(accessiblePets.list())를 넘기는 데서 보장된다 (#443 리뷰)
  assert.equal(await destinationAfterSocialLogin(async () => [{ id: "1" }], "/home"), "/home");
});

test("#442-S1 [경계] 가족 초대처럼 돌아갈 곳이 따로 있으면 반려동물이 없어도 그곳으로 보낸다", async () => {
  // 초대받은 새 회원은 아직 반려동물이 없다. 등록 화면으로 보내면 초대 코드 입력 흐름이 끊긴다 (#443 리뷰)
  assert.equal(await destinationAfterSocialLogin(async () => [], "/family/join"), "/family/join");
});

test("#442-S4 [외부] 반려동물 목록을 확인하지 못해도 로그인은 끝났으므로 오류 없이 원래 가려던 곳으로 보낸다", async () => {
  const failing = async (): Promise<unknown[]> => { throw new Error("network down"); };

  assert.equal(await destinationAfterSocialLogin(failing, "/home"), "/home");
});

test("#455-S1 #455-S2 카카오·구글 인가 주소에 계정 선택(prompt=select_account)을 싣는다", () => {
  for (const [provider, clientId] of [["kakao", "kakao-key"], ["google", "google-key"]] as const) {
    const url = new URL(startSocialLogin({
      provider, clientId, origin, returnTo: "/home", storage: memoryStorage(), createState: () => "s-1",
    }));

    assert.equal(url.searchParams.get("prompt"), "select_account", `provider=${provider}`);
  }
});
