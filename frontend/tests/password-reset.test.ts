import assert from "node:assert/strict";
import test from "node:test";
import { createEmailVerificationApi } from "../features/member/api/emailVerificationApi.ts";
import { ServerEmailVerification } from "../features/member/emailVerification.ts";
import { canChangePassword } from "../features/member/types/account.ts";
import { createMemberSession } from "../features/member/session.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";

type Call = { url: string; method?: string; body?: unknown };

function server(respond: (call: Call) => Response) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      const call = {
        url: String(url),
        method: options?.method,
        body: options?.body ? JSON.parse(String(options.body)) : undefined,
      };
      calls.push(call);
      return respond(call);
    },
  });
  return { http, calls };
}

const SENT = { email: "a@test.com", expiresAt: "2026-11-30T03:05:00Z", retryAfter: "2026-11-30T03:01:00Z", expiresInSeconds: 300, retryAfterSeconds: 60 };
const CONFIRMED = { verificationToken: "reset-token-1", expiresAt: "2026-11-30T03:30:00Z", expiresInSeconds: 1800 };
const NO_CONTENT = () => new Response(null, { status: 204 });
const RESET = "/api/v1/auth/password-reset";

test("#280-S16 비밀번호 찾기 인증은 보내기·확인 모두 PASSWORD_RESET으로 부르고, 확인한 이메일에만 토큰을 준다", async () => {
  const { http, calls } = server((call) => call.url.endsWith("/confirm") ? Response.json(CONFIRMED) : Response.json(SENT, { status: 202 }));
  const now = () => Date.parse("2026-11-30T03:00:00Z");
  const verification = new ServerEmailVerification(createEmailVerificationApi(http, now, "PASSWORD_RESET"), now);

  const sent = await verification.send(" A@Test.com ");
  await verification.verify("a@test.com", "629503");

  assert.deepEqual(calls, [
    { url: "/api/v1/auth/email-verifications", method: "POST", body: { email: "a@test.com", purpose: "PASSWORD_RESET" } },
    { url: "/api/v1/auth/email-verifications/confirm", method: "POST", body: { email: "a@test.com", purpose: "PASSWORD_RESET", code: "629503" } },
  ]);
  assert.equal(sent.expiresAt, now() + 300_000);
  assert.equal(verification.token("A@TEST.com"), CONFIRMED.verificationToken);
  assert.equal(verification.token("b@test.com"), null);
});

test("#280-S16 서버의 400 문구는 그대로 화면으로 전달된다", async () => {
  const { http } = server(() => Response.json({ code: "VALIDATION", message: "이메일 인증을 다시 해 주세요." }, { status: 400 }));
  const auth = createMemberSession(http, new DemoAuthRepository());

  await assert.rejects(
    auth.resetPassword({ email: "a@test.com", password: "New-password-1", confirmation: "New-password-1", verificationToken: "used-token" }),
    { status: 400, message: "이메일 인증을 다시 해 주세요." },
  );
});

test("#280-S16 두 비밀번호가 다르거나, 규칙에 맞지 않거나, 토큰이 없으면 서버를 부르지 않는다", async () => {
  const { http, calls } = server(NO_CONTENT);
  const auth = createMemberSession(http, new DemoAuthRepository());
  const valid = { email: "a@test.com", password: "New-password-1", confirmation: "New-password-1", verificationToken: "reset-token-1" };

  await assert.rejects(auth.resetPassword({ ...valid, confirmation: "new-password-2" }), /비밀번호 확인이 일치하지 않아요/);
  await assert.rejects(auth.resetPassword({ ...valid, password: "short", confirmation: "short" }), /8~72자/);
  // 새 비밀번호는 대문자·소문자·숫자·특수문자를 모두 포함해야 한다. 서버 검사는 발표 뒤에 맞춘다 (#1045, 12/9 QA)
  for (const password of ["new-password-1", "NEW-PASSWORD-1", "New-password", "Newpassword1"]) {
    await assert.rejects(auth.resetPassword({ ...valid, password, confirmation: password }), /대문자·소문자·숫자·특수문자/, password);
  }
  await assert.rejects(auth.resetPassword({ ...valid, verificationToken: null }), /이메일 인증을 먼저 완료해 주세요/);
  assert.equal(calls.length, 0);
});

test("#280-S16 바꾸기는 이메일을 소문자로 맞춰 이메일·토큰·새 비밀번호를 보내고, 204면 값 없이 끝나며 로그인 상태로 만들지 않는다", async () => {
  const { http, calls } = server(NO_CONTENT);
  const auth = createMemberSession(http, new DemoAuthRepository());

  const result = await auth.resetPassword({ email: " A@Test.com ", password: "New-password-1", confirmation: "New-password-1", verificationToken: "reset-token-1" });

  // 204라 돌려주는 값이 없다
  assert.equal(result, undefined);
  assert.deepEqual(calls.map((call) => call.url), [RESET]);
  assert.deepEqual(calls[0].body, { email: "a@test.com", verificationToken: "reset-token-1", newPassword: "New-password-1" });
  assert.equal(auth.sessionSource(), null);
});

test("#280-S16 체험의 비밀번호 변경은 이 탭의 데모 계정만 바꾸고 서버를 부르지 않는다", async () => {
  const { http, calls } = server(NO_CONTENT);
  const demo = new DemoAuthRepository();
  await demo.signUp({ email: "a@test.com", password: "old-password-1", nickname: "보호자" });
  const auth = createMemberSession(http, demo);

  await auth.resetDemoPassword({ email: " A@Test.com ", password: "new-password-1" });

  await assert.doesNotReject(demo.signIn({ email: "a@test.com", password: "new-password-1" }));
  await assert.rejects(demo.signIn({ email: "a@test.com", password: "old-password-1" }));
  await assert.rejects(auth.resetDemoPassword({ email: "b@test.com", password: "new-password-1" }), /이 탭에서 가입한 데모 계정만/);
  assert.equal(calls.length, 0);
});

test("#891-S1 소셜로만 가입한 계정(hasPassword false)에는 비밀번호 변경 메뉴가 없고, 비밀번호가 있는 계정과 데모 계정에는 있다", () => {
  assert.equal(canChangePassword({ hasPassword: false }), false);
  assert.equal(canChangePassword({}), true);
  assert.equal(canChangePassword({ demo: true }), true);
});
