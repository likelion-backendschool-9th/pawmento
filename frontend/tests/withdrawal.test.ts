import assert from "node:assert/strict";
import test from "node:test";
import { createMemberSession } from "../features/member/session.ts";
import { createWithdrawal, WITHDRAWAL_UNCONFIRMED } from "../features/member/utils/withdrawal.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";

// 시나리오는 docs/member/withdrawal-screen.md(#701-S2~S5)에 있다. 이슈 #771

type Call = { path: string; method: string; body: string | null; contentType: string | null };
function server(reply: (call: Call) => Response | Promise<Response>) {
  const calls: Call[] = [];
  const http = createApiClient({
    fetch: async (url, init) => {
      const call = { path: String(url), method: init?.method ?? "GET", body: init?.body ? String(init.body) : null, contentType: new Headers(init?.headers).get("Content-Type") };
      calls.push(call);
      return reply(call);
    },
  });
  return { http, calls };
}

const PASSWORD_MEMBER = { id: 7, email: "a@test.com", nickname: "보리 보호자", role: "USER", hasPassword: true };
const SOCIAL_MEMBER = { ...PASSWORD_MEMBER, id: 8, email: "b@test.com", hasPassword: false };
const withdrawals = (calls: Call[]) => calls.filter((call) => call.method === "DELETE");

// 회원 조회로 로그인한 세션과, 탈퇴 창이 쓰는 제출기를 같은 세션으로 만든다
async function signedIn(member: typeof PASSWORD_MEMBER, withdraw: (call: Call) => Response | Promise<Response>, me: () => Response = () => Response.json(member)) {
  const { http, calls } = server((call) => call.method === "DELETE" ? withdraw(call) : me());
  const auth = createMemberSession(http, new DemoAuthRepository());
  const account = (await auth.current())!;
  const submit = createWithdrawal({ withdraw: (request) => auth.withdraw(request), current: () => auth.current() });
  return { auth, account, calls, submit };
}

test("#701-S2 #701-S3 비밀번호 회원은 비밀번호로, 소셜로만 가입한 회원은 가입 이메일로 탈퇴를 한 번 보내고 204면 로그인 상태를 비운다", async () => {
  const password = await signedIn(PASSWORD_MEMBER, () => new Response(null, { status: 204 }));
  assert.equal(password.account.hasPassword, undefined, "비밀번호 칸을 고름");
  assert.deepEqual(await password.submit({ memberId: password.account.id, confirmation: { password: "password-1" }, checkOnly: false }), { status: "withdrawn" });
  assert.deepEqual(withdrawals(password.calls).map((call) => [call.path, call.body, call.contentType]),
    [["/api/v1/members/me", JSON.stringify({ memberId: 7, password: "password-1" }), "application/json"]], "창을 연 회원의 id를 함께 보냄");
  assert.equal(password.auth.sessionSource(), null, "로그인 상태가 빔");
  assert.equal(password.calls.some((call) => call.path.endsWith("/auth/logout")), false, "서버가 쿠키를 지웠으므로 로그아웃을 부르지 않음");

  const social = await signedIn(SOCIAL_MEMBER, () => new Response(null, { status: 204 }));
  assert.equal(social.account.hasPassword, false, "가입 이메일 칸을 고름");
  assert.deepEqual(await social.submit({ memberId: social.account.id, confirmation: { email: "b@test.com" }, checkOnly: false }), { status: "withdrawn" });
  assert.deepEqual(withdrawals(social.calls).map((call) => call.body), [JSON.stringify({ memberId: 8, email: "b@test.com" })]);
});

test("#701-S4 본인 확인이 틀려 400 VALIDATION이면 서버 문구로 거절을 알리고 로그인 상태를 그대로 둔다", async () => {
  const { auth, account, submit } = await signedIn(PASSWORD_MEMBER,
    () => Response.json({ code: "VALIDATION", message: "비밀번호가 맞지 않아요." }, { status: 400 }));
  assert.deepEqual(await submit({ memberId: account.id, confirmation: { password: "wrong-pass" }, checkOnly: false }),
    { status: "rejected", message: "비밀번호가 맞지 않아요." });
  assert.equal(auth.sessionSource(), "http");
});

test("#701-S5 결과를 모르는 실패면 세션을 다시 확인해 401·다른 회원은 결과를 확정하지 않고, 같은 회원이면 다시 시도하게 하며, 계정이 바뀌어 서버가 403으로 거절하면 탈퇴되지 않았다고 알리고, 응답 전에 다시 눌러도 요청은 하나다", async () => {
  const unavailable = () => Response.json({ code: "UNAVAILABLE", message: "잠시 뒤 다시 시도해 주세요." }, { status: 503 });
  const cases: { name: string; me: () => Response; expected: unknown }[] = [
    { name: "세션 401", me: () => Response.json({ code: "UNAUTHORIZED" }, { status: 401 }), expected: { status: "unconfirmed", message: WITHDRAWAL_UNCONFIRMED, signOut: false } },
    { name: "다른 회원", me: () => Response.json({ ...PASSWORD_MEMBER, id: 99 }), expected: { status: "unconfirmed", message: WITHDRAWAL_UNCONFIRMED, signOut: true } },
    { name: "같은 회원", me: () => Response.json(PASSWORD_MEMBER), expected: { status: "notWithdrawn", message: "탈퇴하지 못했어요. 다시 시도해 주세요." } },
    { name: "세션 확인 실패", me: unavailable, expected: { status: "checkFailed", message: "연결을 확인한 뒤 다시 시도해 주세요." } },
  ];
  for (const { name, me, expected } of cases) {
    let meNow = () => Response.json(PASSWORD_MEMBER);
    const { account, submit } = await signedIn(PASSWORD_MEMBER, unavailable, () => meNow());
    meNow = me;
    assert.deepEqual(await submit({ memberId: account.id, confirmation: { password: "password-1" }, checkOnly: false }), expected, name);
  }

  // 다른 탭에서 계정이 바뀌어 서버가 거절하면(403) 세션 확인 없이 탈퇴되지 않았다고 알린다 (#155-S27, #798 리뷰)
  const changed = await signedIn(PASSWORD_MEMBER, () => Response.json({ code: "FORBIDDEN", message: "로그인한 계정이 바뀌어 탈퇴하지 않았어요. 다시 확인해 주세요." }, { status: 403 }));
  assert.deepEqual(await changed.submit({ memberId: changed.account.id, confirmation: { password: "password-1" }, checkOnly: false }),
    { status: "accountChanged", message: "로그인한 계정이 바뀌어 탈퇴하지 않았어요. 다시 확인해 주세요." });
  assert.equal(changed.calls.filter((call) => call.method === "GET").length, 1, "처음 로그인 확인 말고 세션을 다시 읽지 않음");

  // 네트워크 오류도 세션 확인으로 간다. 세션 확인부터 하는 다시 시도는 탈퇴 요청을 보내지 않는다
  const offline = await signedIn(PASSWORD_MEMBER, () => { throw new TypeError("Failed to fetch"); });
  assert.equal((await offline.submit({ memberId: offline.account.id, confirmation: { password: "password-1" }, checkOnly: false }))?.status, "notWithdrawn");
  assert.equal((await offline.submit({ memberId: offline.account.id, confirmation: { password: "password-1" }, checkOnly: true }))?.status, "notWithdrawn");
  assert.equal(withdrawals(offline.calls).length, 1, "세션 확인만 다시 함");

  // 응답 전 두 번째 누름은 요청 없이 무시된다
  let release!: () => void;
  const slow = await signedIn(PASSWORD_MEMBER, () => new Promise<Response>((resolve) => { release = () => resolve(new Response(null, { status: 204 })); }));
  const input = { memberId: slow.account.id, confirmation: { password: "password-1" }, checkOnly: false };
  const first = slow.submit(input);
  assert.equal(await slow.submit(input), null, "두 번째 누름");
  await new Promise((resolve) => setImmediate(resolve));
  release();
  assert.deepEqual(await first, { status: "withdrawn" });
  assert.equal(withdrawals(slow.calls).length, 1);
});
