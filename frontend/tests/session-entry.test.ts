import { resolveProtectedAccess } from "../features/member/utils/access.ts";
import { createMemberSession } from "../features/member/session.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";
import test from "node:test";
import assert from "node:assert/strict";
import { createSessionEntry } from "../features/member/utils/sessionEntry.ts";
import type { Account, SessionSource } from "../features/member/types/account.ts";
import { emptyWorkspace } from "../features/shell/types/workspace.ts";
import { isHttpEntryRoute } from "../features/shell/utils/httpEntryRoute.ts";

const account: Account = { id: "7", nickname: "가족", email: "family@example.com" };
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}
function setup() {
  let source: SessionSource = "http";
  const workspace = emptyWorkspace();
  workspace.selectedPetId = "demo-pet";
  const calls: string[] = [];
  const dependencies = {
    auth: {
      current: async (): Promise<Account | null> => account,
      sessionSource: () => source,
      signOut: async () => { source = null; },
    },
    life: { registerMember: async () => { calls.push("register"); return { status: "ACTIVE" }; } },
    workspace: { load: async () => { calls.push("load"); return workspace; } },
  };
  return { dependencies, workspace, calls, source(value: SessionSource) { source = value; } };
}

test("#391-S1 HTTP 인증·복구·refresh는 손상되거나 차단된 데모 저장소에 접근하지 않는다", async () => {
  const f = setup();
  f.dependencies.life.registerMember = async () => { assert.fail("브라우저 회원 저장 금지"); };
  f.dependencies.workspace.load = async () => { assert.fail("브라우저 workspace 조회 금지"); };
  const entry = createSessionEntry(f.dependencies);
  await entry.restore();
  assert.equal(entry.getSnapshot().account?.id, account.id);
  assert.equal(entry.getSnapshot().sessionSource, "http");
  assert.deepEqual(entry.getSnapshot().state, emptyWorkspace());
  await entry.authenticate(account);
  await entry.refresh();
  assert.equal(entry.getSnapshot().sessionReady, true);
  assert.equal(entry.getSnapshot().sessionError, "");
});

test("#391-S2 세션 확인 실패는 미인증과 구분하고 재시도로 복구한다", async () => {
  const f = setup();
  f.dependencies.auth.current = async () => { throw Error("offline"); };
  const entry = createSessionEntry(f.dependencies);
  await entry.restore();
  assert.equal(entry.getSnapshot().sessionError, "offline");
  const failed = entry.getSnapshot();
  assert.equal(resolveProtectedAccess(failed.sessionReady, failed.account, failed.sessionError), "recovery-required", "직접 로그인 페이지도 오류 복구");
  assert.equal(entry.getSnapshot().account, null);
  assert.equal(entry.getSnapshot().sessionReady, true);
  f.dependencies.auth.current = async () => account;
  await entry.restore();
  assert.equal(entry.getSnapshot().account?.id, account.id);
  assert.equal(entry.getSnapshot().sessionError, "");
  f.dependencies.auth.current = async () => null;
  await entry.restore();
  assert.equal(entry.getSnapshot().account, null);
  assert.equal(entry.getSnapshot().sessionError, "");
});

test("#391-S3 이전 복구 응답과 취소된 effect는 새 계정을 덮어쓰지 못한다", async () => {
  const f = setup();
  const pending = deferred<Account | null>();
  f.dependencies.auth.current = () => pending.promise;
  const entry = createSessionEntry(f.dependencies);
  const restore = entry.restore();
  await entry.authenticate({ ...account, id: "8" });
  pending.resolve(account);
  await restore;
  assert.equal(entry.getSnapshot().account?.id, "8");
  const cancelled = deferred<Account | null>();
  f.dependencies.auth.current = () => cancelled.promise;
  const second = entry.restore();
  entry.cancel();
  cancelled.resolve(account);
  await second;
  assert.equal(entry.getSnapshot().account, null);

  const response = deferred<Response>();
  const auth = createMemberSession(createApiClient({ fetch: () => response.promise }), new DemoAuthRepository());
  const oldCookieCheck = auth.current();
  await auth.startDemo();
  response.resolve(new Response(JSON.stringify({ ...account, id: 7 }), { status: 200, headers: { "Content-Type": "application/json" } }));
  assert.equal(await oldCookieCheck, null);
  assert.equal(auth.sessionSource(), "demo", "늦은 쿠키 응답은 실제 인증 출처도 복원하지 않음");

  for (const order of [[0, 1], [1, 0]]) {
    const responses = [deferred<Response>(), deferred<Response>()];
    let request = 0;
    const actualAuth = createMemberSession(createApiClient({ fetch: () => responses[request++].promise }), new DemoAuthRepository());
    const actualEntry = createSessionEntry({ ...setup().dependencies, auth: actualAuth });
    const first = actualEntry.restore();
    actualEntry.cancel();
    const second = actualEntry.restore();
    const pendingRequests = [first, second];
    for (const index of order) {
      responses[index].resolve(new Response(JSON.stringify({ ...account, id: 7 }), { status: 200, headers: { "Content-Type": "application/json" } }));
      await pendingRequests[index];
    }
    assert.equal(actualEntry.getSnapshot().account?.id, "7", `200 응답 순서=${order}`);
    assert.equal(actualEntry.getSnapshot().sessionSource, "http");
    assert.equal(actualEntry.getSnapshot().sessionReady, true);
  }
});

test("#391-S4 명시적 데모만 기존 회원 등록·workspace와 refresh 오류/재시도를 유지한다", async () => {
  const f = setup();
  f.source("demo");
  const entry = createSessionEntry(f.dependencies);
  await entry.authenticate({ ...account, demo: true });
  assert.equal(entry.getSnapshot().state.selectedPetId, "demo-pet");
  assert.deepEqual(f.calls, ["register", "load"]);
  f.dependencies.workspace.load = async () => { throw Error("storage blocked"); };
  await assert.rejects(entry.refresh(), /storage blocked/);
  assert.equal(entry.getSnapshot().error, "storage blocked");
  assert.equal(entry.getSnapshot().account?.id, account.id);
  f.dependencies.workspace.load = async () => emptyWorkspace();
  await entry.refresh();
  assert.equal(entry.getSnapshot().error, "");
  assert.equal(entry.getSnapshot().loading, false);
  f.dependencies.life.registerMember = async () => ({ status: "SUSPENDED" });
  await assert.rejects(entry.authenticate(account), /활동이 제한/);
  assert.equal(entry.getSnapshot().account, null);
});

test("#391-S5 로그아웃 뒤 지연된 데모 refresh와 준비 결과는 이전 기록을 복원하지 않는다", async () => {
  const f = setup();
  f.source("demo");
  const entry = createSessionEntry(f.dependencies);
  await entry.authenticate(account);
  const load = deferred<ReturnType<typeof emptyWorkspace>>();
  f.dependencies.workspace.load = () => load.promise;
  const refresh = entry.refresh();
  await entry.signOut();
  load.resolve(f.workspace);
  await refresh;
  assert.equal(entry.getSnapshot().account, null);
  assert.deepEqual(entry.getSnapshot().state, emptyWorkspace());
  assert.equal(entry.getSnapshot().loading, false);
  const prepare = deferred<Account>();
  const demo = entry.startDemo(() => prepare.promise);
  f.source("http");
  await entry.authenticate({ ...account, id: "8" });
  prepare.resolve(account);
  await demo;
  assert.equal(entry.getSnapshot().account?.id, "8");
  assert.deepEqual(entry.getSnapshot().state, emptyWorkspace());

  const paths: string[] = [];
  let logoutRequests = 0;
  const logoutSuccess = deferred<Response>();
  const actualAuth = createMemberSession(createApiClient({ fetch: async (input) => {
    const path = String(input);
    paths.push(path);
    if (path.endsWith("/members/me")) return new Response(JSON.stringify({ ...account, id: 7 }), { status: 200, headers: { "Content-Type": "application/json" } });
    logoutRequests += 1;
    return logoutRequests <= 2 ? new Response(JSON.stringify({ message: "unavailable" }), { status: 503 }) : logoutSuccess.promise;
  } }), new DemoAuthRepository());
  const actualEntry = createSessionEntry({ ...setup().dependencies, auth: actualAuth });
  await actualEntry.restore();
  await assert.rejects(actualEntry.signOut());
  assert.equal(actualEntry.getSnapshot().recoveryAction, "sign-out");
  assert.equal(actualEntry.getSnapshot().account, null);
  await actualEntry.restore(); // 화면 재시도도 다시 503인 경우
  assert.equal(actualEntry.getSnapshot().account, null);
  assert.notEqual(actualEntry.getSnapshot().sessionError, "");
  await assert.rejects(actualEntry.startDemo(async () => { assert.fail("실패한 로그아웃을 데모로 우회 금지"); }), /로그아웃/);
  const retry = actualEntry.restore();
  assert.equal(actualEntry.getSnapshot().sessionReady, false);
  assert.equal(actualEntry.getSnapshot().account, null);
  logoutSuccess.resolve(new Response(null, { status: 204 }));
  await retry;
  assert.equal(actualEntry.getSnapshot().sessionError, "");
  assert.equal(actualEntry.getSnapshot().recoveryAction, "session");
  assert.equal(actualEntry.getSnapshot().account, null);
  assert.equal(actualAuth.sessionSource(), null);
  assert.equal(paths.filter((path) => path.endsWith("/members/me")).length, 1, "로그아웃 재시도에서 회원 조회하지 않음");
  assert.equal(logoutRequests, 3);
});

test("#391-S6 HTTP 업무 직접 URL은 차단하고 이미 연결된 관리·커뮤니티·정보 지도는 보존한다", () => {
  for (const path of ["/pets", "/pets/new", "/pets/manage/1", "/pets/manage/1/family", "/family/join", "/family/invite/code", "/community", "/community/new", "/community/1/edit", "/places", "/more", "/account", "/me", "/me/activity", "/feed/%EC%B4%88%EC%BD%94-1234", "/feed/%EC%B4%88%EC%BD%94-1234/"]) {
    assert.equal(isHttpEntryRoute(path), true, path);
  }
  for (const path of ["/home", "/settings", "/pets/1", "/pets/1/diary", "/pets/1/diary/1/edit", "/pets/1/questions/answers/new", "/pets/1/calendar", "/pets/1/garden/mailbox", "/pets/manage/1/diary", "/admin/questions", "/feed", "/feed/", "/feed/a/b"]) {
    assert.equal(isHttpEntryRoute(path), false, path);
  }
});
