import assert from "node:assert/strict";
import test from "node:test";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { consentPath, safeReturnTo } from "../features/member/consent.ts";
import { resolveProtectedAccess } from "../features/member/utils/access.ts";
import { ApiError, createApiClient } from "../lib/http/apiClient.ts";

// 시나리오는 docs/member/signup-consent.md의 3. 동의 전 막기(#506-R3), 4. 동의하기(#506-R4)에 있다.
// 동의 화면으로 보내는 화면 이동(#506-S12)은 [직접] 확인이라, 화면이 쓰는 API 요청과 판단 함수만 여기서 확인한다

type Call = { url: string; method?: string; body?: string; contentType?: string };

function server(respond: (call: Call) => Response, onError?: (error: ApiError) => void) {
  const calls: Call[] = [];
  const http = createApiClient({
    async fetch(url, options) {
      const headers = (options?.headers ?? {}) as Record<string, string>;
      const call = {
        url: String(url),
        method: options?.method,
        body: options?.body ? String(options.body) : undefined,
        contentType: headers["Content-Type"],
      };
      calls.push(call);
      return respond(call);
    },
    onError,
  });
  return { http, calls };
}

const MEMBER = { id: 7, email: "a@example.com", nickname: "보리 보호자", tag: "0427", role: "USER" };

test("#506-S9 동의하기는 묶음 버전과 체크한 항목을, 동의하지 않음은 JSON 헤더와 빈 본문을 보낸다", async () => {
  const { http, calls } = server(() => new Response(null, { status: 204 }));
  const api = createMemberApi(http);

  await api.agreeConsent({ version: 1, agreed: ["TERMS_OF_SERVICE", "PRIVACY", "AGE_14"] });
  await api.declineConsent();

  assert.deepEqual(
    calls.map(({ method, url, body, contentType }) => [method, url, body, contentType]),
    [
      ["POST", "/api/v1/members/me/consents", "{\"version\":1,\"agreed\":[\"TERMS_OF_SERVICE\",\"PRIVACY\",\"AGE_14\"]}", "application/json"],
      // 서버가 Content-Type: application/json을 요구한다. 다른 사이트의 폼 요청은 415로 막힌다 (#506-S10)
      ["POST", "/api/v1/members/me/consents/decline", "{}", "application/json"],
    ],
  );
});

test("#506-S5 회원 정보의 consentRequired가 true면 계정에 표시되고 보호 화면은 동의 화면으로 가야 한다. false면 계정에 남기지 않는다", async () => {
  let required = true;
  const { http } = server(() => Response.json({ ...MEMBER, consentRequired: required }));
  const api = createMemberApi(http);

  const blocked = await api.current();
  assert.equal(blocked?.consentRequired, true);
  assert.equal(resolveProtectedAccess(true, blocked), "consent-required");

  required = false;
  const allowed = await api.current();
  // 계정을 통째로 비교하는 곳과 어긋나지 않게 false는 칸을 만들지 않는다 (#446)
  assert.deepEqual(allowed, { id: "7", email: "a@example.com", nickname: "보리 보호자", tag: "0427", role: "USER" });
  assert.equal(resolveProtectedAccess(true, allowed), "allowed");
});

test("#506-S12 어떤 API든 403 CONSENT_REQUIRED를 받으면 HTTP 클라이언트가 그 오류를 알리고, 부른 쪽에도 그대로 던진다", async () => {
  const errors: ApiError[] = [];
  const { http } = server(
    () => Response.json({ code: "CONSENT_REQUIRED", message: "약관에 동의해 주세요." }, { status: 403 }),
    (error) => errors.push(error),
  );

  await assert.rejects(http.get("/pets"), (error: unknown) => error instanceof ApiError && error.code === "CONSENT_REQUIRED");

  assert.deepEqual(errors.map((error) => [error.status, error.code]), [[403, "CONSENT_REQUIRED"]]);
});

test("#506-S12 동의 화면 주소는 원래 가려던 주소를 담고, 돌아갈 주소는 앱 안의 경로만 받는다", () => {
  assert.equal(consentPath("/diaries?petId=1"), "/consent?returnTo=%2Fdiaries%3FpetId%3D1");
  assert.equal(safeReturnTo("/diaries?petId=1"), "/diaries?petId=1");
  for (const unsafe of [null, "", "https://evil.example", "//evil.example", "/\\evil.example", "/consent"])
    assert.equal(safeReturnTo(unsafe), "/home", `돌아갈 주소 ${unsafe}`);
});
