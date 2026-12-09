import assert from "node:assert/strict";
import test from "node:test";
import { createFamilyApi } from "../features/family/api/familyApi.ts";
import { createInviteCodeRestore, forgetInviteCode, recallInviteCode, rememberInviteCode } from "../features/family/utils/inviteCodeMemory.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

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
  return { api: createFamilyApi(http), calls };
}

test("#133-S24 가족 목록은 서버의 숫자 회원 id를 문자열로 바꾸고, 닉네임이 없는 회원도 그대로 둔다", async () => {
  const { api, calls } = server(() =>
    Response.json({
      owner: { memberId: 1, nickname: "다윗", tag: "0427" },
      members: [
        { memberId: 2, nickname: "수민", tag: "1093", joinedAt: "2026-11-25T03:00:00Z" },
        { memberId: 3, nickname: null, tag: null, joinedAt: "2026-11-25T04:00:00Z" },
      ],
    }),
  );

  assert.deepEqual(await api.list("42"), {
    owner: { memberId: "1", nickname: "다윗", tag: "0427" },
    members: [
      { memberId: "2", nickname: "수민", tag: "1093", joinedAt: "2026-11-25T03:00:00Z" },
      { memberId: "3", nickname: null, tag: null, joinedAt: "2026-11-25T04:00:00Z" },
    ],
  });
  assert.deepEqual(calls, [{ url: "/api/v1/families?petId=42", method: "GET", body: undefined }]);
});

test("#133-S24 초대 코드 발급은 petId를 숫자로 보내고 코드와 서버 유효 시간을 그대로 돌려준다", async () => {
  const { api, calls } = server(() =>
    Response.json({ code: "K7Q2M9XA", expiresAt: "2026-11-26T03:00:00Z", remainingValidityMs: 599_800 }, { status: 201 }),
  );

  assert.deepEqual(await api.issueCode("42"), {
    code: "K7Q2M9XA",
    expiresAt: "2026-11-26T03:00:00Z",
    remainingValidityMs: 599_800,
  });
  assert.deepEqual(calls, [{ url: "/api/v1/families/invite-codes", method: "POST", body: { petId: 42 } }]);
});

test("#133-S24 초대 코드 확인은 코드와 반려동물을 본문으로 보내고 서버의 남은 시간만 읽는다", async () => {
  const { api, calls } = server(() => Response.json({ remainingValidityMs: 0 }));

  assert.equal(await api.checkCode("42", "K7Q2M9XA"), 0);
  assert.deepEqual(calls, [{
    url: "/api/v1/families/invite-codes/check", method: "POST", body: { petId: 42, code: "K7Q2M9XA" },
  }]);

  const broken = server(() => Response.json({}));
  await assert.rejects(broken.api.checkCode("42", "K7Q2M9XA"), { code: "INVALID_RESPONSE" });
});

test("#133-S25 코드로 참여는 앞뒤 공백을 지워 보내고, 반려동물 id를 문자열로 바꾼다", async () => {
  const { api, calls } = server(() => Response.json({ petId: 42, name: "보리", tag: "0001" }));

  assert.deepEqual(await api.join("  k7q2m9xa "), { id: "42", name: "보리", tag: "0001" });
  assert.deepEqual(calls, [{ url: "/api/v1/families/members", method: "POST", body: { code: "k7q2m9xa" } }]);
});

test("#133-S25 쓸 수 없는 코드는 서버의 code와 문구를 그대로 전한다", async () => {
  const { api } = server(() =>
    Response.json({ code: "NOT_FOUND", message: "사용할 수 없는 초대 코드입니다." }, { status: 404 }),
  );

  await assert.rejects(api.join("ZZZZZZZZ"), { code: "NOT_FOUND", message: "사용할 수 없는 초대 코드입니다." });
});

test("#133-S23 내가 가족인 반려동물 목록은 id를 문자열로 바꾸고 순서를 지킨다", async () => {
  const { api, calls } = server(() =>
    Response.json([
      { petId: 10, name: "보리", tag: "0001", joinedAt: "2026-11-24T03:00:00Z" },
      { petId: 20, name: "콩이", tag: "0002", joinedAt: "2026-11-25T03:00:00Z" },
    ]),
  );

  assert.deepEqual(await api.myPets(), [
    { id: "10", name: "보리", tag: "0001", joinedAt: "2026-11-24T03:00:00Z" },
    { id: "20", name: "콩이", tag: "0002", joinedAt: "2026-11-25T03:00:00Z" },
  ]);
  assert.deepEqual(calls, [{ url: "/api/v1/families/pets", method: "GET", body: undefined }]);
});

test("#133-S24 로그인이 풀리면 UNAUTHORIZED로 알린다", async () => {
  const { api } = server(() =>
    Response.json({ code: "UNAUTHORIZED", message: "로그인이 필요합니다." }, { status: 401 }),
  );

  await assert.rejects(api.list("42"), { code: "UNAUTHORIZED" });
  await assert.rejects(api.myPets(), { code: "UNAUTHORIZED" });
});

test("#133-S24 소유주의 내보내기는 그 가족의 id와 petId로, 가족의 나가기는 /members/me와 petId로 본문 없는 DELETE를 보낸다", async () => {
  const { api, calls } = server(() => new Response(null, { status: 204 }));

  await api.removeMember("42", "7");
  await api.leave("42");

  assert.deepEqual(calls, [
    { url: "/api/v1/families/members/7?petId=42", method: "DELETE", body: undefined },
    { url: "/api/v1/families/members/me?petId=42", method: "DELETE", body: undefined },
  ]);
});

test("#133-S24 숫자가 아닌 반려동물 id나 가족 id는 서버에 보내지 않고 NOT_FOUND다", async () => {
  const { api, calls } = server(() => assert.fail("예상하지 않은 서버 요청"));

  for (const petId of ["..", "0", "-1", "abc", ""]) {
    await assert.rejects(api.list(petId), { code: "NOT_FOUND" });
    await assert.rejects(api.issueCode(petId), { code: "NOT_FOUND" });
  }
  // 화면은 memberId가 null이면 버튼을 그리지 않는다. 혹시 빈 값이 넘어와도 요청을 보내지 않는다

  // ../me 같은 값이 경로에 들어가 다른 API(나가기)를 부르지 않게 막는다
  for (const memberId of ["me", "../me", "0", "-1", "abc", ""]) {
    await assert.rejects(api.removeMember("42", memberId), { code: "NOT_FOUND" });
  }
  await assert.rejects(api.removeMember("..", "7"), { code: "NOT_FOUND" });
  await assert.rejects(api.leave("abc"), { code: "NOT_FOUND" });
  assert.equal(calls.length, 0);
});

test("#133-S24 내보내기·나가기 거절은 서버의 code와 문구를 그대로 전한다", async () => {
  for (const [status, code, message] of [
    [403, "FORBIDDEN", "이 반려동물의 소유주나 가족만 할 수 있습니다."],
    [404, "NOT_FOUND", "이 반려동물의 가족이 아닙니다."],
    [409, "CONFLICT", "소유주는 가족에서 빠질 수 없습니다. 먼저 소유주를 넘기거나 반려동물을 삭제해 주세요."],
  ] as const) {
    const { api } = server(() => Response.json({ code, message }, { status }));
    await assert.rejects(api.removeMember("42", "7"), { code, message });
    await assert.rejects(api.leave("42"), { code, message });
  }
});

test("#133-S24 안전한 정수 범위를 넘는 회원 id는 숫자든 문자열이든 쓰지 않아(null), 서로 다른 두 가족이 같은 id로 섞이지 않는다", async () => {
  // JSON 숫자 9007199254740993은 읽는 순간 9007199254740992가 되어 두 회원이 구별되지 않는다
  const { api } = server(() =>
    new Response(
      '{"owner":{"memberId":1,"nickname":"다윗","tag":"0427"},"members":['
        + '{"memberId":9007199254740993,"nickname":"가","tag":"0001","joinedAt":"2026-11-25T03:00:00Z"},'
        + '{"memberId":9007199254740992,"nickname":"나","tag":"0002","joinedAt":"2026-11-25T04:00:00Z"},'
        + '{"memberId":9007199254740991,"nickname":"다","tag":"0003","joinedAt":"2026-11-25T05:00:00Z"}]}',
      { headers: { "Content-Type": "application/json" } },
    ),
  );

  const family = await api.list("42");

  assert.deepEqual(family.members.map((member) => member.memberId), [null, null, "9007199254740991"]);

  // 지금은 숫자 계약이라, 회원 id가 문자열로 와도 안전한 범위를 넘으면 믿지 않는다
  const text = server(() =>
    Response.json({
      owner: { memberId: "1", nickname: "다윗", tag: "0427" },
      members: [
        { memberId: "9007199254740993", nickname: "가", tag: "0001", joinedAt: "2026-11-25T03:00:00Z" },
        { memberId: "9007199254740991", nickname: "나", tag: "0002", joinedAt: "2026-11-25T04:00:00Z" },
      ],
    }),
  );
  const textFamily = await text.api.list("42");
  assert.equal(textFamily.owner.memberId, "1");
  assert.deepEqual(textFamily.members.map((member) => member.memberId), [null, "9007199254740991"]);
});

test("#133-S23 안전한 정수 범위를 넘는 반려동물 id는 숫자든 문자열이든 '가족으로 함께하는 친구'에서 빠져, 두 반려동물이 같은 링크로 섞이지 않는다", async () => {
  // JSON 숫자 9007199254740993은 읽는 순간 9007199254740992가 되어 두 반려동물이 구별되지 않는다
  const { api } = server(() =>
    new Response(
      "["
        + '{"petId":9007199254740993,"name":"가","tag":"0001","joinedAt":"2026-11-24T03:00:00Z"},'
        + '{"petId":9007199254740992,"name":"나","tag":"0002","joinedAt":"2026-11-24T04:00:00Z"},'
        + '{"petId":9007199254740991,"name":"다","tag":"0003","joinedAt":"2026-11-24T05:00:00Z"}'
        + "]",
      { headers: { "Content-Type": "application/json" } },
    ),
  );

  assert.deepEqual(await api.myPets(), [
    { id: "9007199254740991", name: "다", tag: "0003", joinedAt: "2026-11-24T05:00:00Z" },
  ]);

  // 지금은 숫자 계약이라, 반려동물 id가 문자열로 와도 안전한 범위를 넘으면 목록에서 뺀다
  const text = server(() =>
    Response.json([
      { petId: "9007199254740993", name: "가", tag: "0001", joinedAt: "2026-11-24T03:00:00Z" },
      { petId: "9007199254740991", name: "나", tag: "0002", joinedAt: "2026-11-24T04:00:00Z" },
    ]),
  );
  assert.deepEqual(await text.api.myPets(), [
    { id: "9007199254740991", name: "나", tag: "0002", joinedAt: "2026-11-24T04:00:00Z" },
  ]);
});

test("#133-S25 가입 응답의 반려동물 id가 안전한 범위를 넘으면 숫자든 문자열이든 id는 null이다", async () => {
  const big = server(() =>
    new Response('{"petId":9007199254740993,"name":"보리","tag":"0001"}', {
      headers: { "Content-Type": "application/json" },
    }),
  );
  assert.deepEqual(await big.api.join("K7Q2M9XA"), { id: null, name: "보리", tag: "0001" });

  const text = server(() => Response.json({ petId: "9007199254740993", name: "보리", tag: "0001" }));
  assert.deepEqual(await text.api.join("K7Q2M9XA"), { id: null, name: "보리", tag: "0001" });
});

test("#133-S24 관리 목록 [가족]에서 반올림된 반려동물 id로 들어오면 가족 API는 어떤 요청도 보내지 않고, 안전한 범위의 가장 큰 id는 그대로 요청한다", async () => {
  // GET /pets의 숫자 9007199254740993은 String(petId)에서 "9007199254740992"가 된다
  const { api, calls } = server(() => assert.fail("예상하지 않은 서버 요청"));

  for (const petId of ["9007199254740992", "9007199254740993", "99999999999999999999"]) {
    await assert.rejects(api.list(petId), { code: "NOT_FOUND" });
    await assert.rejects(api.issueCode(petId), { code: "NOT_FOUND" });
    await assert.rejects(api.removeMember(petId, "7"), { code: "NOT_FOUND" });
    await assert.rejects(api.leave(petId), { code: "NOT_FOUND" });
  }
  await assert.rejects(api.removeMember("42", "9007199254740992"), { code: "NOT_FOUND" });
  assert.equal(calls.length, 0);

  // 안전한 정수 범위의 가장 큰 id는 그대로 요청한다
  const max = server(() => new Response(null, { status: 204 }));
  await max.api.removeMember("9007199254740991", "9007199254740991");
  await max.api.leave("9007199254740991");
  assert.deepEqual(max.calls, [
    { url: "/api/v1/families/members/9007199254740991?petId=9007199254740991", method: "DELETE", body: undefined },
    { url: "/api/v1/families/members/me?petId=9007199254740991", method: "DELETE", body: undefined },
  ]);
});

test("#1079-S2 소유주가 만든 초대 코드를 계정·반려동물별로 기억하고, 남았는지는 기기 시계가 아니라 서버가 정하며, 깨진 값과 막힌 저장소는 기억이 없는 것으로 보고, 확인 중에 새 코드를 만들면 늦게 온 확인 결과를 버린다", async () => {
  const saved = new Map<string, string>();
  const store = {
    getItem: (key: string) => saved.get(key) ?? null,
    setItem: (key: string, value: string) => { saved.set(key, value); },
    removeItem: (key: string) => { saved.delete(key); },
  };
  const code = { code: "K7Q2M9XA", expiresAt: "2026-12-09T07:10:00Z" };

  rememberInviteCode(store, "1", "10", code);
  assert.deepEqual(recallInviteCode(store, "1", "10"), code, "같은 계정·반려동물이면 다시 들어와도 같은 코드");
  assert.equal(recallInviteCode(store, "2", "10"), null, "다른 계정은 기억을 보지 못함");
  assert.equal(recallInviteCode(store, "1", "11"), null, "다른 반려동물도 따로 기억함");

  rememberInviteCode(store, "1", "10", code);
  forgetInviteCode(store, "1", "10");
  assert.equal(recallInviteCode(store, "1", "10"), null, "가족을 내보내면 기억도 지움");

  saved.set("pawmento.inviteCode.1.10", "{깨진 값");
  assert.equal(recallInviteCode(store, "1", "10"), null);
  saved.set("pawmento.inviteCode.1.10", JSON.stringify({ code: 123, expiresAt: code.expiresAt }));
  assert.equal(recallInviteCode(store, "1", "10"), null);
  assert.equal(saved.size, 0, "모양이 틀린 값도 지움");

  // 사생활 보호 모드처럼 저장소를 쓸 수 없어도 화면은 깨지지 않는다
  const blocked = {
    getItem: () => { throw new Error("blocked"); },
    setItem: () => { throw new Error("blocked"); },
    removeItem: () => { throw new Error("blocked"); },
  };
  assert.doesNotThrow(() => rememberInviteCode(blocked, "1", "10", code));
  assert.equal(recallInviteCode(blocked, "1", "10"), null);
  assert.doesNotThrow(() => forgetInviteCode(blocked, "1", "10"));
  assert.equal(recallInviteCode(null, "1", "10"), null);

  // 다시 들어와 기억한 코드를 서버에 확인한다. 남아 있으면 같은 코드, 없으면 기억을 지운다 (#1084 리뷰)
  const next = { code: "N3W8C0DE", expiresAt: "2026-12-09T07:12:00Z" };
  const restore = createInviteCodeRestore();
  rememberInviteCode(store, "1", "10", code);
  assert.deepEqual(await restore.restore(store, "1", "10", async () => 600_000), { code: code.code, remainingMs: 600_000 });
  assert.equal(await restore.restore(store, "1", "10", async () => 0), null);
  assert.equal(recallInviteCode(store, "1", "10"), null, "서버에 없는 코드는 기억에서 지움");

  // 기기 시계가 저장한 만료 시각(서버 시각)을 지났어도, 서버가 남았다고 하면 같은 코드를 복원한다 (#1084 리뷰)
  const realNow = Date.now;
  Date.now = () => Date.parse(code.expiresAt) + 60_000;
  try {
    rememberInviteCode(store, "1", "10", code);
    assert.deepEqual(await restore.restore(store, "1", "10", async () => 300_000), { code: code.code, remainingMs: 300_000 },
      "기기 시계가 빨라도 서버의 남은 시간으로 복원");
  } finally {
    Date.now = realNow;
  }

  // 확인 응답이 새 발급보다 늦게 오면, 남아 있다는 응답이어도 예전 코드를 보여 주지 않는다
  for (const [label, remainingMs] of [["남아 있음", 600_000], ["없음", 0]] as const) {
    rememberInviteCode(store, "1", "10", code);
    let answer!: (ms: number) => void;
    const pending = restore.restore(store, "1", "10", () => new Promise<number>((resolve) => { answer = resolve; }));
    restore.invalidate();
    rememberInviteCode(store, "1", "10", next);
    answer(remainingMs);
    assert.equal(await pending, null, `${label}: 발급 뒤에 온 확인 결과는 버림`);
    assert.deepEqual(recallInviteCode(store, "1", "10"), next, `${label}: 새로 기억한 코드는 그대로`);
  }
  // 예전 코드를 지울 때도 그사이 기억한 다른 코드는 지우지 않는다
  forgetInviteCode(store, "1", "10", code.code);
  assert.deepEqual(recallInviteCode(store, "1", "10"), next);
});
