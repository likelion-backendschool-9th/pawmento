import assert from "node:assert/strict";
import { test } from "node:test";

import { createNotion, requestJson } from "./clients.mjs";

const response = (status, body, headers = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json", ...headers } });

test("#340-S1 할 일 DB의 열 이름이나 종류가 다르면 쓰기 전에 무엇이 다른지 알리고 멈춘다", async () => {
  const properties = {
    "할 일": { type: "title" },
    상태: { type: "select" },
    "GitHub 담당": { type: "rich_text" },
    파트: { type: "multi_select" },
    PR: { type: "url" },
    브랜치: { type: "rich_text" },
    마감일: { type: "date" },
  };
  const calls = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    fetchFn: async (url, init) => {
      calls.push(`${init.method} ${url}`);
      return response(200, { properties });
    },
  });

  await assert.rejects(notion.checkSchema(), /상태\(status\): select, 이슈\(number\): 없음/);
  assert.deepEqual(calls, ["GET https://api.notion.com/v1/data_sources/ds"]);
});

test("#340-S1 [외부] 429는 Retry-After만큼 기다렸다 다시 보내고, 4xx는 바로 실패하며, 5xx는 다시 보내지 않게 할 수 있다", async () => {
  const waits = [];
  const replies = [response(429, {}, { "retry-after": "2" }), response(200, { ok: true })];
  const result = await requestJson(async () => replies.shift(), "https://api.notion.com/v1/x", {}, {
    wait: async (ms) => waits.push(ms),
  });
  assert.deepEqual(result, { ok: true });
  assert.deepEqual(waits, [2000]);

  await assert.rejects(
    requestJson(async () => response(400, { message: "bad" }), "https://api.notion.com/v1/x", { method: "PATCH" }),
    /PATCH https:\/\/api\.notion\.com\/v1\/x → 400/,
  );

  let sent = 0;
  await assert.rejects(
    requestJson(async () => (sent++, response(502, {})), "https://api.notion.com/v1/pages", { method: "POST" }, {
      retryServerErrors: false,
    }),
    /→ 502/,
  );
  assert.equal(sent, 1);
});

test("#340-S1 [동시성] 행을 만든 뒤 같은 이슈 번호의 행이 둘이면 먼저 만든 행만 남기고 늦게 만든 행을 휴지통으로 보낸다", async () => {
  const page = (id, createdTime) => ({ id, created_time: createdTime, properties: { 이슈: { number: 340 } } });
  const calls = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    fetchFn: async (url, init) => {
      calls.push({ method: init.method, url, body: init.body && JSON.parse(init.body) });
      if (url.endsWith("/query")) {
        return response(200, {
          results: [page("later", "2026-11-30T02:00:01.000Z"), page("first", "2026-11-30T02:00:00.000Z")],
          has_more: false,
        });
      }
      return response(200, {});
    },
  });

  assert.equal(await notion.create({ number: 340, title: "할 일", status: "🥚 대기" }, "https://github.com/o/r/issues/340"), 1);
  const trashed = calls.filter((call) => call.method === "PATCH");
  assert.deepEqual(trashed, [
    { method: "PATCH", url: "https://api.notion.com/v1/pages/later", body: { in_trash: true } },
  ]);
});
