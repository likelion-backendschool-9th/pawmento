import assert from "node:assert/strict";
import test from "node:test";
import { createAdminMemberApi } from "../features/admin/api/adminMemberApi.ts";
import {
  createHttpMemberListSource, createHttpMemberSource, createPreviewMemberListSource, createPreviewMemberSource,
} from "../features/admin/api/adminMemberSource.ts";
import type { AdminMemberLookup, AdminMemberRow } from "../features/admin/types/adminMember.ts";
import {
  currentReportCursor, initialReportHistory, memberReportHistory, memberReportRelationLabels, reportHistoryFailure,
  type MemberReportHistory,
} from "../features/admin/utils/memberReportHistoryState.ts";
import {
  lookupFailure, memberAccessDenied, memberLookupLoad, memberStatusLabels, parseMemberLookup, type MemberLookupLoad,
} from "../features/admin/utils/memberLookupState.ts";
import { initialMemberList, memberListLoad, type MemberListLoad } from "../features/admin/utils/memberListState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const memberDto = (overrides: Record<string, unknown> = {}) => ({
  memberId: "101", nickname: "콩이아빠", tag: "0101", createdAt: "2026-12-05T00:00:00Z", status: "ACTIVE", ownedPetCount: 2,
  ...overrides,
});

type Call = { path: string; body: unknown };

function memberHttp(respond: (call: Call) => unknown) {
  const calls: Call[] = [];
  const http = {
    get: () => assert.fail("회원 조회는 GET으로 검색어를 주소에 두지 않는다"),
    post: async (path: string, body: unknown) => {
      calls.push({ path, body });
      const result = respond({ path, body });
      if (result instanceof Error) throw result;
      return result;
    },
  } as unknown as ApiClient;
  const api = createAdminMemberApi(http);
  return { calls, api, source: createHttpMemberSource(api) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    assert.ok(cause instanceof ApplicationError);
    return cause.code;
  }
  assert.fail("요청이 실패해야 한다");
};

test("#665-S4 숫자는 회원 ID 문자열로, `#`가 있으면 마지막 `#`를 기준으로 닉네임과 태그로 나눠 본문으로 보내고, 찾은 회원은 한국 시간 계정 생성 시각과 상태 이름으로 보이며, 404는 결과 없음, 400은 입력 오류다", async () => {
  const { calls, source } = memberHttp(({ body }) => {
    const query = body as AdminMemberLookup;
    if ("memberId" in query && query.memberId === "103") return memberDto({ memberId: "103", status: "WITHDRAWN" });
    if ("memberId" in query && query.memberId === "400") return new ApiError(400, "VALIDATION", "입력 오류");
    if ("tag" in query && query.tag === "0303") return new ApiError(404, "NOT_FOUND", "없음");
    return memberDto();
  });
  for (const input of ["101", " 콩이아빠#0101 ", "콩#이#0101", "9223372036854775807"]) {
    const query = source.parse(input);
    assert.ok(query, `${input}은 요청한다`);
    await source.lookup(query);
  }
  assert.deepEqual(calls, [
    { path: "/admin/members/lookup", body: { memberId: "101" } },
    { path: "/admin/members/lookup", body: { nickname: "콩이아빠", tag: "0101" } },
    { path: "/admin/members/lookup", body: { nickname: "콩#이", tag: "0101" } },
    { path: "/admin/members/lookup", body: { memberId: "9223372036854775807" } },
  ]);

  assert.deepEqual(await source.lookup({ memberId: "101" }), {
    memberId: "101", nickname: "콩이아빠", tag: "0101", createdAt: "2026.12.05 09:00", status: "ACTIVE", ownedPetCount: 2,
  });
  const withdrawn = await source.lookup({ memberId: "103" });
  assert.equal(memberStatusLabels[withdrawn.status], "탈퇴 처리 중");
  assert.equal(memberStatusLabels.ACTIVE, "정상");

  const missing = await codeOf(source.lookup({ nickname: "콩이아빠", tag: "0303" }));
  assert.equal(missing, "NOT_FOUND");
  assert.equal(lookupFailure(new ApplicationError(missing, "")), "missing");
  const badInput = await codeOf(source.lookup({ memberId: "400" }));
  assert.equal(lookupFailure(new ApplicationError(badInput, "")), "invalid");
});

test("#665-S4 닉네임만, 숫자 4자리가 아닌 태그, 빈 닉네임, 범위 밖 회원 ID, 데모 표기는 요청 없이 입력 오류다", () => {
  for (const input of ["콩이아빠", "콩이아빠#12a4", "#0101", " #0101", "0", "0101", "9223372036854775808",
    "99999999999999999999", "예시-101", "", "   ", "-1"]) {
    assert.equal(parseMemberLookup(input), null, `${JSON.stringify(input)}은 요청하지 않는다`);
  }
  // 길이가 같은 19자리는 자릿값으로 비교한다. 숫자로 바꾸면 2^53을 넘는 값이 반올림돼 경계가 흐려진다
  assert.deepEqual(parseMemberLookup("9223372036854775806"), { memberId: "9223372036854775806" });
  assert.equal(parseMemberLookup("9223372036854775900"), null);
  assert.equal(parseMemberLookup("9999999999999999999"), null);
});

test("#665-S5 응답의 회원 ID가 숫자이거나 십진 문자열이 아니고 모르는 상태이면 일시 오류, 401·403은 로그인·권한 안내다", async () => {
  for (const dto of [memberDto({ memberId: 101 }), memberDto({ memberId: "0101" }), memberDto({ memberId: "abc" }),
    memberDto({ status: "SUSPENDED" }), memberDto({ tag: "101" }), memberDto({ createdAt: "어제" }),
    // 소유 수가 없거나 0 이상 정수가 아니면 0으로 바꾸지 않는다 (#748-R1)
    memberDto({ ownedPetCount: undefined }), memberDto({ ownedPetCount: -1 }), memberDto({ ownedPetCount: "2" }),
    memberDto({ ownedPetCount: 1.5 }), null]) {
    const { source } = memberHttp(() => dto);
    const code = await codeOf(source.lookup({ memberId: "101" }));
    assert.equal(code, "INVALID_RESPONSE");
    assert.equal(lookupFailure(new ApplicationError(code, "")), "error");
  }
  const statuses: [number, string][] = [[500, "error"], [503, "error"], [401, "unauthorized"], [403, "forbidden"]];
  for (const [status, failure] of statuses) {
    const { source } = memberHttp(() => new ApiError(status, "X", "실패"));
    assert.equal(lookupFailure(await source.lookup({ memberId: "101" }).catch((cause) => cause)), failure);
  }
});

test("#665-S5 다시 시도는 마지막 조건으로 새 조회를 시작하고, 새 검색 뒤 늦게 온 이전 응답과 형식 오류 뒤의 응답은 버린다", () => {
  type Load = MemberLookupLoad<AdminMemberLookup, AdminMemberRow>;
  const a = { memberId: "101" }, b = { memberId: "102" };
  const found = (memberId: string) => ({ state: "found" as const, member: { ...memberDto({ memberId }) } as AdminMemberRow });

  let load: Load = { request: 0, query: null };
  load = memberLookupLoad(load, { type: "submit", query: a });
  const failed = memberLookupLoad(load, { type: "settle", request: load.request, result: { state: "error" } });
  const retried = memberLookupLoad(failed, { type: "submit", query: failed.query! });
  assert.deepEqual([retried.query, retried.result, retried.request], [a, undefined, 2], "같은 조건으로 결과를 비우고 다시 조회한다");

  const first = memberLookupLoad(retried, { type: "submit", query: a });
  const second = memberLookupLoad(first, { type: "submit", query: b });
  const late = memberLookupLoad(second, { type: "settle", request: first.request, result: found("101") });
  assert.equal(late.result, undefined, "이전 검색의 늦은 응답은 버린다");
  const settled = memberLookupLoad(late, { type: "settle", request: second.request, result: found("102") });
  assert.equal(settled.result?.state === "found" && settled.result.member.memberId, "102");

  const pending = memberLookupLoad(settled, { type: "submit", query: a });
  const rejected = memberLookupLoad(pending, { type: "reject" });
  assert.deepEqual(rejected.result, { state: "invalid" });
  assert.equal(memberLookupLoad(rejected, { type: "settle", request: pending.request, result: found("101") }), rejected,
    "형식 오류를 낸 뒤에 온 이전 응답은 결과를 바꾸지 않는다");

  const denied = memberLookupLoad(settled, { type: "settle", request: settled.request, result: { state: "forbidden" } });
  assert.deepEqual(denied.result, { state: "forbidden" }, "403이면 이전 결과 대신 권한 안내만 남는다");
});

test("#1081 회원 상세를 닫으면 조건과 결과를 비우고, 닫기 전에 보낸 조회의 늦은 응답은 버리며, 다시 고르면 새로 조회한다", () => {
  type Load = MemberLookupLoad<AdminMemberLookup, AdminMemberRow>;
  const a = { memberId: "101" };
  const found = (memberId: string) => ({ state: "found" as const, member: { ...memberDto({ memberId }) } as AdminMemberRow });

  let load: Load = memberLookupLoad({ request: 0, query: null } as Load, { type: "submit", query: a });
  load = memberLookupLoad(load, { type: "settle", request: load.request, result: found("101") });
  const closed = memberLookupLoad(load, { type: "close" });
  assert.deepEqual([closed.query, closed.result, closed.request], [null, undefined, load.request + 1], "상세와 조건을 모두 비운다");

  const pending = memberLookupLoad(closed, { type: "submit", query: a });
  const closedWhileLoading = memberLookupLoad(pending, { type: "close" });
  assert.equal(memberLookupLoad(closedWhileLoading, { type: "settle", request: pending.request, result: found("101") }),
    closedWhileLoading, "닫은 뒤에 온 이전 조회의 응답은 상세를 다시 열지 않는다");

  const reopened = memberLookupLoad(closedWhileLoading, { type: "submit", query: a });
  assert.deepEqual([reopened.query, reopened.request], [a, closedWhileLoading.request + 1], "같은 회원을 다시 고르면 새로 조회한다");
});

test("#794-S1 데모 출처는 `예시-101`·숫자 ID·정확한 닉네임·태그를 받고 업무 API 없이 소유 수와 함께 찾는다", async () => {
  const source = createPreviewMemberSource();
  assert.equal(source.parse("  예시-101  "), "예시-101");
  assert.equal(source.parse("예시회원"), null);
  assert.equal(source.parse("예시회원#101"), null);

  const byId = await source.lookup(source.parse("101")!);
  assert.deepEqual([byId.memberId, byId.createdAt, byId.status, byId.ownedPetCount], ["예시-101", "2026.12.01 09:10", "ACTIVE", 1]);
  assert.deepEqual(await source.lookup("예시회원#0101"), byId);
  assert.equal((await source.lookup("예시회원#0102")).ownedPetCount, 0);
  assert.equal(await codeOf(source.lookup("예시회원#9999")), "NOT_FOUND");
});

const reportDto = (reportId: number, overrides: Record<string, unknown> = {}) => ({
  reportId: String(reportId), relation: reportId % 2 ? "TARGET_AUTHOR" : "REPORTER", status: "PENDING", reasonType: "SPAM",
  targetType: "POST", createdAt: "2026-12-05T05:00:00Z", processedAt: null, ...overrides,
});

// 회원 A(101)의 관련 신고 25건(1025~1001)을 실제 API처럼 20건씩 커서로 나눈다
function reportHttp(respond?: (call: Call) => unknown) {
  return memberHttp((call) => {
    const override = respond?.(call);
    if (override !== undefined) return override;
    const { memberId, cursor } = call.body as { memberId: string; cursor?: string };
    if (memberId !== "101") return { items: [], nextCursor: null };
    const ids = Array.from({ length: 25 }, (_, index) => 1025 - index).filter((id) => !cursor || id < Number(cursor));
    const items = ids.slice(0, 20).map((id) => reportDto(id));
    return { items, nextCursor: ids.length > 20 ? items[19].reportId : null };
  });
}

test("#748-S6 관련 신고는 회원 ID만 본문으로 보내 첫 20건을 읽고, 받은 커서로 다음 5건, 이전은 메모리의 앞 커서로 가며, 다른 회원은 첫 페이지부터 읽는다", async () => {
  const { calls, api } = reportHttp();
  let history: MemberReportHistory = initialReportHistory;
  const read = async (memberId: string) => {
    const request = history.request;
    const page = await api.listReports({ memberId, cursor: currentReportCursor(history) });
    history = memberReportHistory(history, { type: "settle", request, result: { state: "ready", page } });
    return page;
  };

  const first = await read("101");
  assert.equal(first.items.length, 20);
  assert.equal(first.nextCursor, "1006");
  assert.deepEqual(first.items[0], {
    reportId: "1025", relation: "TARGET_AUTHOR", status: "PENDING", reasonType: "SPAM",
    createdAt: "2026-12-05T05:00:00Z", processedAt: null,
  });
  assert.deepEqual(calls[0], { path: "/admin/members/reports", body: { memberId: "101" } }, "주소에 회원 ID와 커서가 없다");

  history = memberReportHistory(history, { type: "next", cursor: first.nextCursor! });
  const second = await read("101");
  assert.deepEqual(calls[1].body, { memberId: "101", cursor: "1006" });
  assert.deepEqual([second.items.length, second.nextCursor], [5, null], "마지막 페이지라 ‘다음’이 꺼진다");

  history = memberReportHistory(history, { type: "previous" });
  assert.equal(currentReportCursor(history), null);
  assert.equal((await read("101")).items[0].reportId, "1025", "‘이전’은 첫 페이지를 다시 읽는다");
  assert.equal(memberReportHistory(history, { type: "previous" }), history, "첫 페이지에서는 ‘이전’이 없다");

  // 화면은 조회마다 표를 새로 만들어 다른 회원(C)도, 다시 찾은 A도 첫 페이지부터 읽는다
  history = initialReportHistory;
  assert.deepEqual(await read("103"), { items: [], nextCursor: null });
  assert.deepEqual(calls.at(-1)?.body, { memberId: "103" });
  assert.equal(memberReportRelationLabels.REPORTER, "신고자");
  assert.equal(memberReportRelationLabels.TARGET_AUTHOR, "신고 대상 작성자");
});

test("#748-S7 관련 신고가 500이면 일시 오류로 같은 본문을 다시 읽고, 늦게 온 이전 응답은 버리며, 401·403은 회원 결과를 비우고 안내로 바꾼다", async () => {
  let fail = true;
  const { calls, api } = reportHttp(() => (fail ? new ApiError(500, "X", "실패") : undefined));
  const failure = await api.listReports({ memberId: "101", cursor: null }).catch(reportHistoryFailure);
  assert.equal(failure, "error");
  let history = memberReportHistory(initialReportHistory, { type: "settle", request: 0, result: { state: "error" } });
  history = memberReportHistory(history, { type: "retry" });
  assert.deepEqual([history.request, history.result, currentReportCursor(history)], [1, undefined, null]);
  fail = false;
  await api.listReports({ memberId: "101", cursor: currentReportCursor(history) });
  assert.deepEqual(calls.map(({ body }) => body), [{ memberId: "101" }, { memberId: "101" }], "같은 본문으로 다시 읽는다");

  // A의 둘째 페이지를 기다리는 사이 다른 페이지로 옮기면 그 응답은 버린다
  const waiting = memberReportHistory(initialReportHistory, { type: "next", cursor: "1006" });
  const moved = memberReportHistory(waiting, { type: "previous" });
  const late = memberReportHistory(moved, {
    type: "settle", request: waiting.request, result: { state: "ready", page: { items: [], nextCursor: null } },
  });
  assert.equal(late, moved);

  for (const [status, expected] of [[401, "unauthorized"], [403, "forbidden"]] as const) {
    const { api: denied } = reportHttp(() => new ApiError(status, "X", "거절"));
    assert.equal(await denied.listReports({ memberId: "101", cursor: null }).catch(reportHistoryFailure), expected);
    type Load = MemberLookupLoad<AdminMemberLookup, AdminMemberRow>;
    const found: Load = { request: 3, query: { memberId: "101" }, result: { state: "found", member: memberDto() as AdminMemberRow } };
    const cleared = memberLookupLoad(found, { type: "deny", request: found.request, state: expected });
    assert.deepEqual(cleared.result, { state: expected }, "찾은 회원과 이력 대신 안내만 남는다");
    assert.equal(memberLookupLoad(cleared, { type: "settle", request: 3, result: found.result! }), cleared,
      "안내로 바꾼 뒤 온 이전 조회 응답은 결과를 되살리지 않는다");

    // A의 이력을 읽는 중 B를 검색했고, 그 뒤 A의 401·403이 늦게 와도 B의 조회는 이어진다 (PR #962 리뷰)
    const searchingB = memberLookupLoad(found, { type: "submit", query: { memberId: "102" } });
    const lateDeny = memberLookupLoad(searchingB, { type: "deny", request: found.request, state: expected });
    assert.equal(lateDeny, searchingB, "이전 회원의 거절은 새 검색을 덮지 않는다");
    const foundB = memberLookupLoad(lateDeny, {
      type: "settle", request: searchingB.request, result: { state: "found", member: memberDto({ memberId: "102" }) as AdminMemberRow },
    });
    assert.equal(foundB.result?.state === "found" && foundB.result.member.memberId, "102", "B의 응답은 버려지지 않는다");
  }

  for (const page of [{ items: [reportDto(1, { reportId: 1 })], nextCursor: null }, { items: [reportDto(1, { relation: "OWNER" })], nextCursor: null },
    { items: [reportDto(1, { processedAt: "어제" })], nextCursor: null }, { items: [], nextCursor: 1006 }, { items: null, nextCursor: null }]) {
    const { api: odd } = reportHttp(() => page);
    assert.equal(await odd.listReports({ memberId: "101", cursor: null }).catch((cause) => cause.code), "INVALID_RESPONSE");
  }
});

const listDto = (id: number, overrides: Record<string, unknown> = {}) => ({
  memberId: String(id), nickname: `회원${id}`, tag: "0101", createdAt: "2026-12-05T00:00:00Z",
  status: id === 124 ? "WITHDRAWN" : "ACTIVE", ...overrides,
});

// 회원 25명(101~125). 실제 API처럼 회원 ID 내림차순 20명씩 자르고 더 있을 때만 커서를 준다
function listHttp(respond?: (call: Call) => unknown) {
  return memberHttp((call) => {
    const answer = respond?.(call);
    if (answer !== undefined) return answer;
    const cursor = (call.body as { cursor?: string }).cursor;
    const ids = Array.from({ length: 25 }, (_, i) => 125 - i).filter((id) => cursor === undefined || id < Number(cursor));
    const items = ids.slice(0, 20).map((id) => listDto(id));
    return { items, nextCursor: ids.length > 20 ? items.at(-1)!.memberId : null };
  });
}

test("#748-S9 전체 회원 목록은 빈 본문으로 최근 가입 순 20명을 읽고, 받은 커서로 다음 5명, 이전은 메모리의 앞 커서로 가며, 시각은 한국 시간이다", async () => {
  const { calls, api } = listHttp();
  const source = createHttpMemberListSource(api);
  let load: MemberListLoad = initialMemberList;
  const read = async () => {
    const request = load.request;
    const page = await source.listMembers(currentReportCursor(load));
    load = memberListLoad(load, { type: "settle", request, result: { state: "ready", page } });
    return page;
  };

  const first = await read();
  assert.deepEqual(calls[0], { path: "/admin/members/list", body: {} }, "주소에 커서가 없고 첫 페이지는 빈 본문이다");
  assert.deepEqual([first.items.length, first.nextCursor], [20, "106"]);
  assert.deepEqual(first.items[1], {
    memberId: "124", nickname: "회원124", tag: "0101", createdAt: "2026.12.05 09:00", status: "WITHDRAWN",
  });
  assert.equal(memberStatusLabels[first.items[1].status], "탈퇴 처리 중");

  load = memberListLoad(load, { type: "next", cursor: first.nextCursor! });
  const second = await read();
  assert.deepEqual(calls[1].body, { cursor: "106" });
  assert.deepEqual([second.items.map(({ memberId }) => memberId), second.nextCursor],
    [["105", "104", "103", "102", "101"], null], "마지막 페이지라 ‘다음’이 꺼진다");

  load = memberListLoad(load, { type: "previous" });
  assert.equal((await read()).items[0].memberId, "125", "‘이전’은 첫 페이지를 다시 읽는다");
  assert.deepEqual(calls[2].body, {});
  assert.equal(memberListLoad(load, { type: "previous" }), load, "첫 페이지에서는 ‘이전’이 없다");

  const { api: empty } = listHttp(() => ({ items: [], nextCursor: null }));
  assert.deepEqual(await empty.listMembers(null), { items: [], nextCursor: null });
});

test("#748-S9 목록이 500이면 일시 오류로 같은 본문을 다시 읽고, 늦게 온 이전 페이지 응답은 버리며, 401·403은 목록과 회원 결과를 비우고 안내로 바꾼다", async () => {
  let fail = true;
  const { calls, api } = listHttp(() => (fail ? new ApiError(500, "X", "실패") : undefined));
  assert.equal(await api.listMembers(null).catch(reportHistoryFailure), "error");
  let load = memberListLoad(initialMemberList, { type: "settle", request: 0, result: { state: "error" } });
  load = memberListLoad(load, { type: "retry" });
  assert.deepEqual([load.request, load.result, currentReportCursor(load)], [1, undefined, null]);
  fail = false;
  await api.listMembers(currentReportCursor(load));
  assert.deepEqual(calls.map(({ body }) => body), [{}, {}], "같은 본문으로 다시 읽는다");

  const waiting = memberListLoad(initialMemberList, { type: "next", cursor: "106" });
  const moved = memberListLoad(waiting, { type: "previous" });
  assert.equal(memberListLoad(moved, {
    type: "settle", request: waiting.request, result: { state: "ready", page: { items: [], nextCursor: null } },
  }), moved);

  type Load = MemberLookupLoad<AdminMemberLookup, AdminMemberRow>;
  for (const [status, expected] of [[401, "unauthorized"], [403, "forbidden"]] as const) {
    const { api: denied } = listHttp(() => new ApiError(status, "X", "거절"));
    assert.equal(await denied.listMembers(null).catch(reportHistoryFailure), expected);
    // 회원을 찾아 둔 뒤에도, 조회를 기다리는 중에도, 아무것도 찾지 않았어도 안내로 바뀐다
    const found: Load = { request: 3, query: { memberId: "101" }, result: { state: "found", member: memberDto() as AdminMemberRow } };
    const searching: Load = { request: 4, query: { memberId: "102" } };
    for (const before of [found, searching, { request: 0, query: null } as Load]) {
      const blocked = memberLookupLoad(before, { type: "block", state: expected });
      assert.deepEqual(blocked.result, { state: expected });
      assert.equal(memberLookupLoad(blocked, { type: "settle", request: before.request, result: found.result! }), blocked,
        "안내로 바꾼 뒤 온 이전 조회 응답은 결과를 되살리지 않는다");
    }
  }

  for (const page of [{ items: [listDto(101, { memberId: 101 })], nextCursor: null }, { items: [listDto(101, { status: "BANNED" })], nextCursor: null },
    { items: [listDto(101, { tag: "1" })], nextCursor: null }, { items: [], nextCursor: 106 }, { items: null, nextCursor: null }]) {
    const { api: odd } = listHttp(() => page);
    assert.equal(await odd.listMembers(null).catch((cause) => cause.code), "INVALID_RESPONSE");
  }
});

test("#748-S9 목록을 연 뒤 회원 조회나 관련 신고가 401·403이면 이미 불러온 목록도 내리고, 다시 검색하면 목록을 새로 연다", () => {
  type Load = MemberLookupLoad<AdminMemberLookup, AdminMemberRow>;
  const member = memberDto() as AdminMemberRow;
  const found: Load = { request: 3, query: { memberId: "101" }, result: { state: "found", member } };
  assert.equal(memberAccessDenied(found), false, "회원을 찾았으면 목록을 함께 보여 준다");
  for (const state of ["missing", "error", "invalid"] as const)
    assert.equal(memberAccessDenied({ result: { state } }), false, "권한과 상관없는 실패는 목록을 그대로 둔다");

  for (const state of ["unauthorized", "forbidden"] as const) {
    // 목록에서 고른 회원의 관련 신고가 거절됐다
    const denied = memberLookupLoad(found, { type: "deny", request: found.request, state });
    assert.equal(memberAccessDenied(denied), true, "관련 신고 거절은 목록도 내린다");
    // 목록에서 다른 회원을 고른 조회 자체가 거절됐다
    const searching = memberLookupLoad(found, { type: "submit", query: { memberId: "102" } });
    assert.equal(memberAccessDenied(searching), false, "조회를 기다리는 동안은 목록이 남는다");
    const rejected = memberLookupLoad(searching, { type: "settle", request: searching.request, result: { state } });
    assert.equal(memberAccessDenied(rejected), true, "회원 조회 거절도 목록을 내린다");
    // 다시 로그인하거나 권한을 받은 뒤 새로 검색하면 목록을 다시 연다
    assert.equal(memberAccessDenied(memberLookupLoad(rejected, { type: "submit", query: { memberId: "101" } })), false);
  }
});

test("#748-S9 데모 목록은 업무 API 없이 예시 회원을 최근 가입 순으로 보여 주고, 고른 예시 회원 ID로 기본 조회가 찾는다", async () => {
  const page = await createPreviewMemberListSource().listMembers(null);
  assert.deepEqual(page.items.map(({ memberId }) => memberId), ["예시-102", "예시-101"]);
  assert.equal(page.nextCursor, null);
  const lookup = createPreviewMemberSource();
  const query = lookup.parse(page.items[1].memberId);
  assert.ok(query);
  assert.equal((await lookup.lookup(query)).memberId, "예시-101", "목록의 행과 찾은 회원이 같은 ID라 현재 행으로 표시된다");
});
