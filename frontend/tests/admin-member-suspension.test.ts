import assert from "node:assert/strict";
import test from "node:test";
import { createAdminMemberApi } from "../features/admin/api/adminMemberApi.ts";
import { createHttpSuspensionSource } from "../features/admin/api/adminMemberSource.ts";
import { createPreviewSuspensionSource } from "../features/admin/utils/adminPreviewData.ts";
import {
  initialSuspensionLoad, isSuspendedNow, isSuspensionReason, LIFT_REASON_ERROR, SUSPEND_REASON_ERROR, suspensionFailure,
  suspensionLoad, suspensionLoadFailure, suspensionMailState, type SuspensionLoad,
} from "../features/admin/utils/memberSuspensionState.ts";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { formatSuspensionEnd, reloadSuspensionOnSettings, suspensionNotice } from "../features/mypage/utils/suspensionNotice.ts";
import { createSessionEntry } from "../features/member/utils/sessionEntry.ts";
import type { Account } from "../features/member/types/account.ts";
import { emptyWorkspace } from "../features/shell/types/workspace.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const suspension = (overrides: Record<string, unknown> = {}) => ({
  suspensionId: "5", startsAt: "2026-12-09T05:00:00Z", endsAt: "2026-12-16T05:00:00Z", reason: "광고 글 반복 게시",
  suspendedBy: "1", liftedAt: null, liftedBy: null, liftReason: null,
  noticeAttemptedAt: "2026-12-09T05:00:00Z", noticeSentAt: "2026-12-09T05:00:01Z", noticeFailedAt: null,
  ...overrides,
});
const lifted = suspension({
  suspensionId: "2", startsAt: "2026-11-01T05:00:00Z", endsAt: "2026-11-04T05:00:00Z", reason: "욕설",
  liftedAt: "2026-11-02T01:00:00Z", liftedBy: "7", liftReason: "오신고 확인",
});
const ended = suspension({ suspensionId: "3", startsAt: "2026-11-10T05:00:00Z", endsAt: "2026-11-13T05:00:00Z" });

type Call = { path: string; body: unknown };

function suspensionHttp(respond: (call: Call) => unknown) {
  const calls: Call[] = [];
  const http = {
    get: () => assert.fail("이용 정지 API는 회원 ID를 주소에 두지 않는다"),
    post: async (path: string, body: unknown) => {
      calls.push({ path, body });
      const result = respond({ path, body });
      if (result instanceof Error) throw result;
      return result;
    },
  } as unknown as ApiClient;
  return { calls, source: createHttpSuspensionSource(createAdminMemberApi(http)) };
}

const failureOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return suspensionFailure(cause);
  }
  assert.fail("요청이 실패해야 한다");
};

test("#1017-S1 사유를 입력한 그대로 본문으로 보내 정지하고, 다시 읽은 지금 정지로 ‘정지 중’을 표시한다", async () => {
  const { calls, source } = suspensionHttp(({ path }) => path.endsWith("/suspensions")
    ? { ...suspension(), mailSent: true }
    : { active: suspension(), items: [suspension()] });
  assert.ok(isSuspensionReason("  광고 글 반복 게시  "));
  assert.deepEqual(await source.suspend({ memberId: "101", days: 7, reason: "  광고 글 반복 게시  " }),
    { suspensionId: "5", mailSent: true });
  assert.deepEqual(calls[0], {
    path: "/admin/members/suspensions", body: { memberId: "101", days: 7, reason: "  광고 글 반복 게시  " },
  }, "서버가 앞뒤 공백을 지운다");

  let load: SuspensionLoad = suspensionLoad(initialSuspensionLoad, { type: "reload" });
  assert.equal(isSuspendedNow(load), false, "이력을 읽는 동안에는 표시하지 않는다");
  const history = await source.history("101");
  assert.deepEqual(calls[1], { path: "/admin/members/suspensions/history", body: { memberId: "101" } });
  load = suspensionLoad(load, { type: "settle", request: load.request, result: { state: "ready", history } });
  assert.equal(isSuspendedNow(load), true);
  assert.deepEqual([history.active?.suspensionId, history.active?.reason, history.active?.suspendedBy], ["5", "광고 글 반복 게시", "1"]);

  // 다른 탭에서 다시 정지하거나 관리자 계정을 정지하면 서버 문구를 보이고 이력을 다시 읽는다
  for (const message of ["이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.", "관리자 계정은 정지할 수 없어요."]) {
    const rejected = suspensionHttp(() => new ApiError(409, "CONFLICT", message)).source;
    assert.deepEqual(await failureOf(rejected.suspend({ memberId: "101", days: 7, reason: "사유" })), { kind: "conflict", message });
  }
});

test("#1017-S5 해제 사유를 확인하고 지금 보고 있는 정지를 해제한다. 바뀐 정지는 409 문구를 보이고 다시 읽는다", async () => {
  assert.equal(isSuspensionReason(""), false);
  assert.equal(isSuspensionReason("   "), false);
  assert.equal(isSuspensionReason("가".repeat(501)), false);
  assert.equal(isSuspensionReason("가".repeat(500)), true);
  assert.equal(LIFT_REASON_ERROR, "해제 사유는 1~500자로 입력해 주세요.");

  const { calls, source } = suspensionHttp(() => ({ ...suspension({ liftedAt: "2026-12-10T00:00:00Z", liftedBy: "1", liftReason: "오신고 확인" }) }));
  await source.lift({ memberId: "101", suspensionId: "5", reason: "오신고 확인" });
  assert.deepEqual(calls, [{ path: "/admin/members/suspensions/lift", body: { memberId: "101", suspensionId: "5", reason: "오신고 확인" } }]);

  const message = "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.";
  const changed = suspensionHttp(() => new ApiError(409, "CONFLICT", message)).source;
  assert.deepEqual(await failureOf(changed.lift({ memberId: "101", suspensionId: "5", reason: "오신고 확인" })), { kind: "conflict", message });
});

test("#1017-S6 이력은 서버 순서대로, 해제한 정지만 해제 칸이 있고, 이력이 없으면 빈 표다. 모양이 다르면 일시 오류다", async () => {
  const { source } = suspensionHttp(({ body }) => (body as { memberId: string }).memberId === "101"
    ? { active: suspension(), items: [suspension(), ended, lifted] }
    : { active: null, items: [] });
  const a = await source.history("101");
  assert.deepEqual(a.items.map(({ suspensionId }) => suspensionId), ["5", "3", "2"]);
  assert.deepEqual(a.items.map(({ liftedAt, liftReason, liftedBy }) => [liftedAt, liftReason, liftedBy]),
    [[null, null, null], [null, null, null], ["2026-11-02T01:00:00Z", "오신고 확인", "7"]]);
  assert.equal(a.active?.suspensionId, "5");
  assert.deepEqual(await source.history("102"), { active: null, items: [] });

  for (const broken of [
    null,
    { items: [] },
    { active: null, items: null },
    { active: null, items: [suspension({ suspensionId: 5 })] },
    { active: null, items: [suspension({ suspendedBy: "01" })] },
    { active: null, items: [suspension({ endsAt: "내일" })] },
    { active: null, items: [suspension({ reason: "" })] },
    { active: null, items: [suspension({ liftedAt: "2026-12-10T00:00:00Z" })] },
    { active: null, items: [suspension({ liftReason: "사유" })] },
    { active: null, items: [suspension({ noticeSentAt: "보냄" })] },
    { active: suspension(), items: [] },
    { active: lifted, items: [lifted] },
  ]) {
    const { source: broken_ } = suspensionHttp(() => broken);
    assert.equal(suspensionLoadFailure(await broken_.history("101").then(() => null, (cause) => cause)), "error", JSON.stringify(broken));
  }
});

test("#1017-S8 빈 사유는 요청하지 않고, 503은 일시 오류·401·403은 권한 안내·404는 회원 없음이며, 늦은 응답은 버린다", async () => {
  assert.equal(isSuspensionReason(""), false);
  assert.equal(SUSPEND_REASON_ERROR, "정지 사유는 1~500자로 입력해 주세요.");
  const respondWith = (error: ApiError) => suspensionHttp(() => error).source;
  assert.deepEqual(await failureOf(respondWith(new ApiError(503, "UNAVAILABLE", "")).suspend({ memberId: "101", days: 7, reason: "사유" })),
    { kind: "error" });
  assert.deepEqual(await failureOf(respondWith(new ApiError(401, "UNAUTHORIZED", "")).suspend({ memberId: "101", days: 7, reason: "사유" })),
    { kind: "unauthorized" });
  assert.deepEqual(await failureOf(respondWith(new ApiError(403, "FORBIDDEN", "")).lift({ memberId: "101", suspensionId: "5", reason: "사유" })),
    { kind: "forbidden" });
  assert.deepEqual(await failureOf(respondWith(new ApiError(404, "NOT_FOUND", "")).suspend({ memberId: "101", days: 7, reason: "사유" })),
    { kind: "missing" });
  assert.deepEqual(await failureOf(respondWith(new ApiError(400, "VALIDATION", "정지 기간을 확인해 주세요.")).suspend({ memberId: "101", days: 7, reason: "사유" })),
    { kind: "message", message: "정지 기간을 확인해 주세요." }, "400은 서버 문구를 보이고 입력을 남긴다");
  assert.deepEqual(await failureOf(Promise.reject(new TypeError("Failed to fetch"))), { kind: "error" }, "네트워크 오류도 일시 오류다");
  assert.equal(suspensionLoadFailure(new ApiError(401, "UNAUTHORIZED", "")), "unauthorized", "이력 조회의 401도 권한 안내다");

  // 다시 읽는 동안 앞선 요청의 응답이 늦게 오면 버린다. 다시 읽는 동안에도 앞서 읽은 이력은 남는다
  let load = suspensionLoad(initialSuspensionLoad, { type: "settle", request: 0, result: { state: "ready", history: { active: null, items: [] } } });
  const late = load.request;
  load = suspensionLoad(load, { type: "reload" });
  assert.equal(load.result?.state, "ready");
  load = suspensionLoad(load, { type: "settle", request: late, result: { state: "error" } });
  assert.equal(load.result?.state, "ready", "이전 번호의 응답은 버린다");
  assert.equal(load.loading, true);

  // 데모는 예시 회원을 정지·해제할 수 있고 업무 API를 부르지 않는다(이 출처는 HTTP 클라이언트를 받지 않는다)
  const now = new Date("2026-12-09T05:00:00Z");
  const demo = createPreviewSuspensionSource(() => now);
  assert.deepEqual(await demo.history("예시-101"), { active: null, items: [] });
  assert.deepEqual(await demo.suspend({ memberId: "예시-101", days: 3, reason: "  예시 사유  " }), { suspensionId: "2", mailSent: true });
  const suspended = await demo.history("예시-101");
  assert.deepEqual([suspended.active?.reason, suspended.active?.endsAt], ["예시 사유", "2026-12-12T05:00:00.000Z"]);
  assert.deepEqual(await failureOf(demo.suspend({ memberId: "예시-101", days: 7, reason: "다시" })),
    { kind: "conflict", message: "이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요." });
  await demo.lift({ memberId: "예시-101", suspensionId: "2", reason: "확인" });
  const after = await demo.history("예시-101");
  assert.deepEqual([after.active, after.items[0].liftReason], [null, "확인"]);
  assert.equal((await demo.history("예시-102")).items[0].liftReason, "오신고 확인", "예시 해제 이력을 보인다");
  assert.deepEqual(await failureOf(demo.history("예시-999")), { kind: "missing" });
});

test("#1017-S9 안내 메일 상태와 다시 보내기, 결과를 모르는 메일은 확인 뒤에만 resendInDoubt로 보낸다", async () => {
  assert.equal(suspensionMailState(suspension()), "sent");
  assert.equal(suspensionMailState(suspension({ noticeSentAt: null, noticeFailedAt: "2026-12-09T05:00:02Z" })), "failed");
  assert.equal(suspensionMailState(suspension({ noticeSentAt: null })), "pending", "시도 뒤 결과가 없으면 보내는 중이거나 모름");
  assert.equal(suspensionMailState(suspension({ noticeAttemptedAt: null, noticeSentAt: null })), "pending");
  assert.equal(suspensionMailState(suspension({
    noticeAttemptedAt: "2026-12-09T06:00:00Z", noticeSentAt: null, noticeFailedAt: "2026-12-09T05:00:02Z",
  })), "pending", "실패 뒤 새로 시도했으면 그 결과를 아직 모른다");

  const { calls, source } = suspensionHttp(({ body }) => (body as { resendInDoubt?: boolean }).resendInDoubt
    ? { mailSent: true, noticeSentAt: "2026-12-09T07:00:00Z" }
    : new ApiError(409, "SUSPENSION_NOTICE_IN_DOUBT", "안내 메일이 갔는지 확인하지 못했어요. 회원이 이미 받았을 수 있어요. 그래도 보내려면 한 번 더 확인해 주세요."));
  assert.deepEqual(await failureOf(source.resendNotice({ memberId: "101", suspensionId: "5", resendInDoubt: false })), {
    kind: "inDoubt", message: "안내 메일이 갔는지 확인하지 못했어요. 회원이 이미 받았을 수 있어요. 그래도 보내려면 한 번 더 확인해 주세요.",
  });
  assert.deepEqual(await source.resendNotice({ memberId: "101", suspensionId: "5", resendInDoubt: true }),
    { mailSent: true, noticeSentAt: "2026-12-09T07:00:00Z" });
  assert.deepEqual(calls.map(({ path, body }) => [path, body]), [
    ["/admin/members/suspensions/notice", { memberId: "101", suspensionId: "5" }],
    ["/admin/members/suspensions/notice", { memberId: "101", suspensionId: "5", resendInDoubt: true }],
  ], "확인하기 전에는 resendInDoubt를 싣지 않는다");

  const failed = suspensionHttp(() => ({ mailSent: false, noticeSentAt: null })).source;
  assert.deepEqual(await failed.resendNotice({ memberId: "101", suspensionId: "5", resendInDoubt: false }), { mailSent: false, noticeSentAt: null });
  const already = suspensionHttp(() => new ApiError(409, "CONFLICT", "이미 안내 메일을 보냈어요.")).source;
  assert.deepEqual(await failureOf(already.resendNotice({ memberId: "101", suspensionId: "5", resendInDoubt: false })),
    { kind: "conflict", message: "이미 안내 메일을 보냈어요." });
  for (const broken of [{ mailSent: true, noticeSentAt: null }, { mailSent: "true", noticeSentAt: null }, null]) {
    const { source: broken_ } = suspensionHttp(() => broken);
    assert.equal((await failureOf(broken_.resendNotice({ memberId: "101", suspensionId: "5", resendInDoubt: false }))).kind, "error");
  }
  const notSent = suspensionHttp(() => ({ ...suspension({ noticeSentAt: null }), mailSent: false })).source;
  assert.deepEqual(await notSent.suspend({ memberId: "101", days: 7, reason: "사유" }), { suspensionId: "5", mailSent: false });
});

test("#1017-S9 회원 정보의 suspension으로 마이페이지 ‘이용 제한 중’ 카드를 그리고, 없거나 지났으면 그리지 않는다", async () => {
  const respond = (body: unknown) => ({
    get: async () => body,
  }) as unknown as ApiClient;
  const base = { id: 7, email: "a@example.com", nickname: "보리 보호자", role: "USER" };
  const account = await createMemberApi(respond({ ...base, suspension: { endsAt: "2026-12-16T05:00:00Z", reason: "광고 글 반복 게시" } })).current();
  assert.deepEqual(account?.suspension, { endsAt: "2026-12-16T05:00:00Z", reason: "광고 글 반복 게시" });
  assert.equal("suspension" in (await createMemberApi(respond({ ...base, suspension: null })).current())!, false,
    "정지가 아니면 계정에 칸을 만들지 않는다");
  assert.equal("suspension" in (await createMemberApi(respond({ ...base, suspension: { endsAt: "언제", reason: "" } })).current())!, false,
    "모양이 다르면 카드만 보이지 않는다");

  const now = new Date("2026-12-10T00:00:00Z");
  assert.deepEqual(suspensionNotice(account?.suspension, now), {
    reason: "광고 글 반복 게시", endsAt: "2026.12.16 14:00",
    blocked: "커뮤니티 글·댓글 쓰기와 고치기, 좋아요, 신고",
    allowed: "로그인, 글 읽기, 내 기록 보기와 쓰기, 문의하기",
  });
  assert.equal(formatSuspensionEnd("2026-12-16T05:00:00Z"), "2026.12.16 14:00");
  assert.equal(suspensionNotice(undefined, now), null);
  assert.equal(suspensionNotice({ endsAt: "2026-12-09T00:00:00Z", reason: "지난 정지" }, now), null);
});

test("#1017-S9 로그인한 채 정지되거나 해제돼도 설정에 다시 들어오면 회원 정보를 다시 읽어 카드가 지금 상태를 따른다 (PR #1055 리뷰)", async () => {
  const plain: Account = { id: "7", nickname: "보리 보호자", email: "a@example.com" };
  const suspended: Account = { ...plain, suspension: { endsAt: "2026-12-16T05:00:00Z", reason: "광고 글 반복 게시" } };
  let server: Account | Error = plain;
  const entry = createSessionEntry({
    auth: {
      current: async () => { if (server instanceof Error) throw server; return server; },
      sessionSource: () => "http" as const,
      signOut: async () => undefined,
    },
    life: { registerMember: async () => ({ status: "ACTIVE" }) },
    workspace: { load: async () => emptyWorkspace() },
  } as unknown as Parameters<typeof createSessionEntry>[0]);
  await entry.restore();
  const now = new Date("2026-12-10T00:00:00Z");
  const card = () => suspensionNotice(entry.getSnapshot().account?.suspension, now);
  assert.equal(card(), null, "앱을 열 때는 정지가 아니었다");

  server = suspended;
  await reloadSuspensionOnSettings("http", entry.reloadAccount);
  assert.equal(card()?.reason, "광고 글 반복 게시", "홈에 있는 동안 정지되고 설정에 들어오면 카드가 보인다");

  server = plain;
  await reloadSuspensionOnSettings("http", entry.reloadAccount);
  assert.equal(card(), null, "끝나는 시각 전에 해제되면 다시 들어올 때 카드가 사라진다");

  server = suspended;
  let called = 0;
  await reloadSuspensionOnSettings("demo", async () => { called += 1; });
  assert.equal(called, 0, "데모는 다시 읽지 않는다");

  server = new Error("offline");
  await reloadSuspensionOnSettings("http", entry.reloadAccount);
  assert.equal(entry.getSnapshot().account?.id, "7", "다시 읽기가 실패해도 받아 둔 회원 정보로 보인다");
});
