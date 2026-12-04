import assert from "node:assert/strict";
import test from "node:test";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import {
  DEMO_CONSENT_POLICY,
  allAgreed,
  requiredAgreed,
  toSignUpConsent,
  toggleAll,
  toggleItem,
  type ConsentPolicy,
} from "../features/member/consent.ts";
import { LOCATION_TERMS } from "../features/legal/locationTerms.ts";
import { PRIVACY_CONSENT } from "../features/legal/privacyConsent.ts";
import { SERVICE_TERMS } from "../features/legal/serviceTerms.ts";
import { createApiClient } from "../lib/http/apiClient.ts";

// 시나리오는 docs/member/signup-consent.md의 1. 동의 항목과 버전(#506-R1), 2. 이메일 가입 때 동의(#506-R2)에 있다.
// 가입 화면의 체크박스(#506-S11)는 [직접] 확인이라, 화면이 쓰는 판단 함수와 API 요청만 여기서 확인한다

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

const POLICY: ConsentPolicy = {
  version: 1,
  items: [
    { item: "TERMS_OF_SERVICE", version: 1, required: true, path: "/terms/service" },
    { item: "PRIVACY", version: 1, required: true, path: "/terms/privacy" },
    { item: "AGE_14", version: 1, required: true, path: null },
    { item: "LOCATION", version: 1, required: false, path: "/terms/location" },
  ],
};

test("#506-S1 가입 화면은 로그인 없이 동의 정책(묶음 버전과 항목 4개)을 불러온다", async () => {
  const { http, calls } = server(() => Response.json(POLICY));

  const policy = await createMemberApi(http).consentPolicy();

  assert.deepEqual(policy, POLICY);
  assert.deepEqual(calls.map((call) => [call.method ?? "GET", call.url]), [["GET", "/api/v1/consents/policy"]]);
  // 체험 가입이 보여 주는 고정 목록도 서버 정책과 항목·필수 여부가 같다
  assert.deepEqual(
    DEMO_CONSENT_POLICY.items.map(({ item, required }) => [item, required]),
    POLICY.items.map(({ item, required }) => [item, required]),
  );
});

test("#506-S2 가입 요청은 묶음 버전과 체크한 항목을 정책 순서대로 함께 보내고, 위치정보는 체크했을 때만 들어간다", async () => {
  const member = { id: 1, email: "a@test.com", nickname: "보호자" };
  const { http, calls } = server(() => Response.json(member));
  const api = createMemberApi(http);

  await api.signUp({
    email: "a@test.com",
    password: "password123",
    nickname: "보호자",
    verificationToken: "token-1",
    consent: toSignUpConsent(POLICY, new Set(["LOCATION", "AGE_14", "PRIVACY", "TERMS_OF_SERVICE"])),
  });
  await api.signUp({
    email: "a@test.com",
    password: "password123",
    nickname: "보호자",
    verificationToken: "token-1",
    consent: toSignUpConsent(POLICY, new Set(["TERMS_OF_SERVICE", "PRIVACY", "AGE_14"])),
  });

  const signups = calls.filter((call) => call.url === "/api/v1/auth/signup").map((call) => call.body);
  assert.deepEqual(signups, [
    {
      email: "a@test.com",
      password: "password123",
      nickname: "보호자",
      verificationToken: "token-1",
      consent: { version: 1, agreed: ["TERMS_OF_SERVICE", "PRIVACY", "AGE_14", "LOCATION"] },
    },
    {
      email: "a@test.com",
      password: "password123",
      nickname: "보호자",
      verificationToken: "token-1",
      consent: { version: 1, agreed: ["TERMS_OF_SERVICE", "PRIVACY", "AGE_14"] },
    },
  ]);
});

test("#506-S11 필수 3개를 모두 체크해야 가입할 수 있고, 전체 동의는 4개를 한 번에 켜고 끈다", () => {
  let checked: ReadonlySet<string> = new Set();
  assert.equal(requiredAgreed(POLICY, checked), false);

  checked = toggleItem(checked, "TERMS_OF_SERVICE");
  checked = toggleItem(checked, "PRIVACY");
  checked = toggleItem(checked, "LOCATION");
  assert.equal(requiredAgreed(POLICY, checked), false, "만 14세 확인이 빠짐");
  assert.equal(allAgreed(POLICY, checked), false);

  checked = toggleItem(checked, "AGE_14");
  assert.equal(requiredAgreed(POLICY, checked), true);
  assert.equal(allAgreed(POLICY, checked), true);

  checked = toggleItem(checked, "LOCATION");
  assert.equal(requiredAgreed(POLICY, checked), true, "위치정보는 선택");
  assert.equal(allAgreed(POLICY, checked), false);

  checked = toggleAll(POLICY, checked);
  assert.deepEqual([...checked].sort(), ["AGE_14", "LOCATION", "PRIVACY", "TERMS_OF_SERVICE"]);
  checked = toggleAll(POLICY, checked);
  assert.equal(checked.size, 0);

  // "보기"가 여는 본문 페이지(작업 순서 6)의 주소와, 본문·데모 정책의 버전 번호가 같은지만 확인한다.
  // 본문 내용이 바뀌었는지나 서버 ConsentPolicy의 버전은 보지 못한다. 본문을 고치면 서버·본문·데모 정책의 버전을 같은 PR에서 함께 올린다 (#637 리뷰)
  const bodies = [
    { item: "TERMS_OF_SERVICE", path: "/terms/service", doc: SERVICE_TERMS },
    { item: "PRIVACY", path: "/terms/privacy", doc: PRIVACY_CONSENT },
    { item: "LOCATION", path: "/terms/location", doc: LOCATION_TERMS },
  ];
  for (const body of bodies) {
    const item = DEMO_CONSENT_POLICY.items.find((candidate) => candidate.item === body.item);
    assert.equal(item?.path, body.path);
    assert.equal(body.doc.version, item?.version, `${body.item} 본문 버전`);
  }
});
