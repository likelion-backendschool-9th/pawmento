import assert from "node:assert/strict";
import test from "node:test";
import { createAdminMemberApi } from "../features/admin/api/adminMemberApi.ts";
import { createHttpMemberSource, createPreviewMemberSource } from "../features/admin/api/adminMemberSource.ts";
import type { AdminMemberLookup, AdminMemberRow } from "../features/admin/types/adminMember.ts";
import {
  lookupFailure, memberLookupLoad, memberStatusLabels, parseMemberLookup, type MemberLookupLoad,
} from "../features/admin/utils/memberLookupState.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const memberDto = (overrides: Record<string, unknown> = {}) => ({
  memberId: "101", nickname: "콩이아빠", tag: "0101", createdAt: "2026-12-05T00:00:00Z", status: "ACTIVE", ...overrides,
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

test("#665-S4 숫자는 회원 ID 문자열로, `#`가 있으면 마지막 `#`를 기준으로 닉네임과 태그로 나눠 본문으로 보낸다", async () => {
  const { calls, source } = memberHttp(() => memberDto());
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

test("#665-S4 찾은 회원은 한국 시간 계정 생성 시각과 상태 이름으로 보이고, 404는 결과 없음, 400은 입력 오류다", async () => {
  const { source } = memberHttp(({ body }) => {
    const query = body as AdminMemberLookup;
    if ("memberId" in query && query.memberId === "101") return memberDto();
    if ("memberId" in query && query.memberId === "103") return memberDto({ memberId: "103", status: "WITHDRAWN" });
    if ("memberId" in query && query.memberId === "400") return new ApiError(400, "VALIDATION", "입력 오류");
    return new ApiError(404, "NOT_FOUND", "없음");
  });
  assert.deepEqual(await source.lookup({ memberId: "101" }), {
    memberId: "101", nickname: "콩이아빠", tag: "0101", createdAt: "2026.12.05 09:00", status: "ACTIVE",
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

test("#665-S5 응답의 회원 ID가 숫자이거나 십진 문자열이 아니고 모르는 상태이면 일시 오류, 401·403은 로그인·권한 안내다", async () => {
  for (const dto of [memberDto({ memberId: 101 }), memberDto({ memberId: "0101" }), memberDto({ memberId: "abc" }),
    memberDto({ status: "SUSPENDED" }), memberDto({ tag: "101" }), memberDto({ createdAt: "어제" }), null]) {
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
