import assert from "node:assert/strict";
import test from "node:test";
import { rememberSocialLoginError, rememberSocialRestore, takeSocialLoginError, takeSocialRestore } from "../features/member/oauth.ts";
import { createMemberSession } from "../features/member/session.ts";
import { restoreFailure, restoreKeyOf } from "../features/member/utils/withdrawalRestore.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";

// 시나리오는 docs/member/withdrawal-screen.md(#701-S7·S8)에 있다. 이슈 #770

type Call = { path: string; method: string; body: string | null; contentType: string | null };
function server(reply: (path: string) => Response) {
  const calls: Call[] = [];
  const http = createApiClient({
    fetch: async (url, init) => {
      const path = String(url);
      calls.push({ path, method: init?.method ?? "GET", body: init?.body ? String(init.body) : null, contentType: new Headers(init?.headers).get("Content-Type") });
      return reply(path);
    },
  });
  return { http, calls };
}

function memoryStorage() {
  const values = new Map<string, string>();
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => void values.set(key, value),
    removeItem: (key: string) => void values.delete(key),
  };
}

const MEMBER = { id: 7, email: "a@test.com", nickname: "보리 보호자", role: "USER" };
const KEY = "0123456789abcdef0123456789abcdef";
const PENDING = (body: Record<string, unknown> = { restoreKey: KEY }) => Response.json({ code: "WITHDRAWAL_PENDING", message: "탈퇴를 신청한 계정이에요. 복구하면 다시 쓸 수 있어요.", ...body }, { status: 409 });

test("#701-S7 로그인이 409 WITHDRAWAL_PENDING이면 그 안내의 복구 키로 복구를 묻고, 복구는 그 키를 실어 받은 회원으로 로그인한다. 소셜 콜백의 409도 키와 함께 로그인 화면의 복구로 이어진다", async () => {
  const { http, calls } = server((path) => path.endsWith("/auth/login") ? PENDING() : Response.json(MEMBER));
  const auth = createMemberSession(http, new DemoAuthRepository());

  const pending = await auth.signIn({ email: "a@test.com", password: "password-1" }).then(() => null, (cause: unknown) => cause);
  assert.equal(restoreKeyOf(pending), KEY, "창을 연 로그인 시도의 복구 키");
  assert.equal(auth.sessionSource(), null, "아직 로그인 상태가 아님");
  assert.equal(restoreKeyOf(Object.assign(new Error("다른 오류"), { code: "CONFLICT" })), null);

  // 다른 탭이 복구 쿠키를 바꿔도 서버가 키로 거르도록, 복구는 창이 받아 둔 키를 싣는다(#777 리뷰)
  const account = await auth.restore(KEY);
  const restore = calls.at(-1)!;
  assert.deepEqual([restore.method, restore.path, restore.body, restore.contentType], ["POST", "/api/v1/auth/restore", JSON.stringify({ restoreKey: KEY }), "application/json"]);
  assert.equal(account.id, "7");
  assert.equal(auth.sessionSource(), "http", "복구하면 로그인됨");

  // 키 없는 409는 복구를 묻지 않고 서버 문구를 그대로 둔다
  const { http: old } = server(() => PENDING({}));
  const keyless = await createMemberSession(old, new DemoAuthRepository()).signIn({ email: "a@test.com", password: "password-1" }).then(() => null, (cause: unknown) => cause);
  assert.equal(restoreKeyOf(keyless), null);

  // 소셜 콜백은 실패 문구 대신 복구 키를 탭 저장소에 남기고, 로그인 화면이 한 번만 꺼낸다
  const storage = memoryStorage();
  rememberSocialRestore(storage, KEY);
  assert.equal(takeSocialLoginError(storage), null, "실패 팝업이 아님");
  assert.equal(takeSocialRestore(storage), KEY);
  assert.equal(takeSocialRestore(storage), null, "새로고침해도 다시 묻지 않음");
  rememberSocialLoginError(storage, "로그인하지 못했어요.");
  assert.equal(takeSocialRestore(storage), null, "일반 실패는 복구를 묻지 않음");
});

test("#701-S8 복구가 403이면 다시 로그인하라고 알리고 로그인 상태로 두지 않으며, 그 밖의 실패는 다시 시도할 수 있다", async () => {
  const { http } = server(() => Response.json({ code: "FORBIDDEN", message: "복구할 수 없어요. 다시 로그인해 주세요." }, { status: 403 }));
  const auth = createMemberSession(http, new DemoAuthRepository());

  const denied = await auth.restore(KEY).then(() => null, (cause: unknown) => cause);
  assert.deepEqual(restoreFailure(denied), { message: "복구할 수 없어요. 다시 로그인해 주세요.", retry: false });
  assert.equal(auth.sessionSource(), null);

  const { http: down } = server(() => Response.json({ code: "UNAVAILABLE", message: "잠시 뒤 다시 시도해 주세요." }, { status: 503 }));
  const unavailable = await createMemberSession(down, new DemoAuthRepository()).restore(KEY).then(() => null, (cause: unknown) => cause);
  assert.deepEqual(restoreFailure(unavailable), { message: "복구하지 못했어요. 잠시 뒤 다시 시도해 주세요.", retry: true });
  assert.deepEqual(restoreFailure(new TypeError("Failed to fetch")), { message: "복구하지 못했어요. 잠시 뒤 다시 시도해 주세요.", retry: true }, "네트워크 오류");
});
