import assert from "node:assert/strict";
import { test } from "node:test";

import { createNotion, requestJson } from "./clients.mjs";

const response = (status, body, headers = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json", ...headers } });

const schemaUrl = "https://api.notion.com/v1/data_sources/ds";
const nonCreatableColumns = {
  "할 일": { id: "title", type: "title" },
  상태: { id: "status", type: "status" },
  "상위 이슈": { id: "parent", type: "relation" },
};

test("#340-S1 할 일 DB에 종류가 다른 열이 있으면 쓰기 전에 알리고 멈춘다 (고침 #405: 누락 열은 자동 생성)", async () => {
  const properties = {
    ...nonCreatableColumns,
    상태: { type: "select" },
    "GitHub 담당": { type: "rich_text" },
    라벨: { type: "multi_select" },
    파트: { type: "multi_select" },
    PR: { type: "url" },
    브랜치: { type: "rich_text" },
    마감일: { type: "date" },
    진행: { type: "rich_text" },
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
  assert.deepEqual(calls, [`GET ${schemaUrl}`]);
});

test("#405-S1 빠진 일반 열만 한 요청으로 만들고 확인하며 다시 실행해도 추가하지 않는다", async () => {
  const initial = { ...nonCreatableColumns, 우선순위: { id: "priority", type: "select" } };
  const additions = {
    이슈: { number: { format: "number" } },
    "GitHub 담당": { multi_select: { options: [] } },
    라벨: { multi_select: { options: [] } },
    파트: { multi_select: { options: [] } },
    PR: { url: {} },
    브랜치: { rich_text: {} },
    마감일: { date: {} },
    진행: { rich_text: {} },
  };
  const created = Object.fromEntries(
    Object.entries(additions).map(([name, definition]) => [name, { id: name, type: Object.keys(definition)[0] }]),
  );
  const calls = [];
  let properties = initial;
  const notion = createNotion({
    token: "fake-notion",
    dataSourceId: "ds",
    fetchFn: async (url, init) => {
      assert.equal(url, schemaUrl);
      calls.push(init.method);
      if (init.method === "GET") return response(200, { properties });
      assert.equal(init.method, "PATCH");
      assert.deepEqual(JSON.parse(init.body), { properties: additions });
      properties = { ...initial, ...created };
      return response(200, {});
    },
  });

  await notion.checkSchema();
  assert.deepEqual(calls, ["GET", "PATCH", "GET"]);
  await notion.checkSchema();
  assert.deepEqual(calls.slice(3), ["GET"]);
});

test("#405-S1 생성 실패나 재조회에서 어긋난 열을 발견하면 이유를 알리고 멈춘다", async () => {
  const initial = {
    ...nonCreatableColumns,
    이슈: { type: "number" },
    "GitHub 담당": { type: "rich_text" },
    라벨: { type: "multi_select" },
    파트: { type: "multi_select" },
    PR: { type: "url" },
    브랜치: { type: "rich_text" },
    마감일: { type: "date" },
  };
  const cases = [
    { patchStatus: 502, after: initial, error: /만들지 못했습니다 \(진행\).*502/, calls: ["GET", "PATCH"] },
    { patchStatus: 200, after: initial, error: /진행\(rich_text\): 없음/, calls: ["GET", "PATCH", "GET"] },
    {
      patchStatus: 200,
      after: { ...initial, 상태: { id: "replaced", type: "status" }, 진행: { type: "rich_text" } },
      error: /기존 열 ID가 바뀌었습니다 — 상태/,
      calls: ["GET", "PATCH", "GET"],
    },
  ];
  for (const { patchStatus, after, error, calls: expectedCalls } of cases) {
    const calls = [];
    const notion = createNotion({
      token: "fake-notion",
      dataSourceId: "ds",
      fetchFn: async (url, init) => {
        assert.equal(url, schemaUrl);
        calls.push(init.method);
        if (init.method === "GET") return response(200, { properties: calls.length === 1 ? initial : after });
        assert.equal(init.method, "PATCH");
        return response(patchStatus, {}, { "Retry-After": "0" });
      },
    });

    const description = String(error);
    await assert.rejects(notion.checkSchema(), error, description);
    assert.deepEqual(calls, expectedCalls, description);
  }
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

test("#340-S1 [동시성] 행을 만든 뒤 같은 번호의 행이 먼저 있으면 방금 만든 행만 휴지통으로 보내고, 다른 행은 늦게 만들어졌어도 건드리지 않는다", async () => {
  const page = (id, createdTime) => ({ id, created_time: createdTime, properties: { 이슈: { number: 340 } } });
  // created: 이 실행이 만든 행의 id, existing: 같은 번호로 조회되는 행들
  const run = async (created, existing) => {
    const trashed = [];
    const notion = createNotion({
      token: "t",
      dataSourceId: "ds",
      fetchFn: async (url, init) => {
        if (init.method === "POST" && url.endsWith("/pages")) return response(200, { id: created });
        if (url.endsWith("/query")) return response(200, { results: existing, has_more: false });
        if (init.method === "PATCH") trashed.push({ url, body: JSON.parse(init.body) });
        return response(200, {});
      },
    });
    const result = await notion.create({ number: 340, title: "할 일", status: "🥚 대기" }, "https://github.com/o/r/issues/340");
    return { result, trashed };
  };

  // 다른 실행(또는 팀원)이 먼저 만든 행이 있으면 방금 만든 행을 지운다
  assert.deepEqual(
    await run("mine", [page("mine", "2026-11-30T02:01:00.000Z"), page("earlier", "2026-11-30T02:00:00.000Z")]),
    { result: 1, trashed: [{ url: "https://api.notion.com/v1/pages/mine", body: { in_trash: true } }] },
  );
  // 방금 만든 행이 가장 먼저면, 뒤에 팀원이 직접 만든 행이 있어도 지우지 않는다
  assert.deepEqual(
    await run("mine", [page("mine", "2026-11-30T02:00:00.000Z"), page("manual", "2026-11-30T02:01:00.000Z")]),
    { result: 0, trashed: [] },
  );
});

test("#363-S4 담당자는 이모지 표에 있으면 이모지를 붙인 태그로, 없으면 아이디만 다중 선택에 넣고, 쉼표가 든 라벨은 공백으로 바꾼다", async () => {
  const sent = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    assigneeEmoji: { "isle-blu": "🦔" },
    fetchFn: async (url, init) => {
      sent.push(JSON.parse(init.body));
      return response(200, {});
    },
  });

  await notion.update("row", { assignees: ["isle-blu", "lakesole"], labels: ["bug, urgent", "chore"] });
  assert.deepEqual(sent[0].properties, {
    "GitHub 담당": { multi_select: [{ name: "🦔 isle-blu" }, { name: "lakesole" }] },
    라벨: { multi_select: [{ name: "bug urgent" }, { name: "chore" }] },
  });
});

test("#363-S4 GitHub 담당 열이 아직 텍스트면 태그를 쉼표로 이어 써서, 열을 바꾸기 전에 온 이벤트도 실패하지 않는다", async () => {
  const properties = {
    "할 일": { type: "title" },
    상태: { type: "status" },
    이슈: { type: "number" },
    "GitHub 담당": { type: "rich_text" },
    라벨: { type: "multi_select" },
    파트: { type: "multi_select" },
    PR: { type: "url" },
    브랜치: { type: "rich_text" },
    마감일: { type: "date" },
    "상위 이슈": { type: "relation" },
    진행: { type: "rich_text" },
  };
  const sent = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    assigneeEmoji: { "isle-blu": "🦔" },
    fetchFn: async (url, init) => {
      if (init.method === "GET") return response(200, { properties });
      sent.push(JSON.parse(init.body));
      return response(200, {});
    },
  });

  await notion.checkSchema();
  await notion.update("row", { assignees: ["isle-blu", "lakesole"] });
  assert.deepEqual(sent[0].properties, {
    "GitHub 담당": { rich_text: [{ type: "text", text: { content: "🦔 isle-blu, lakesole" } }] },
  });
});

test("#393-S1 상위 이슈는 상위 행으로 가는 관계로 쓰고 상위 이슈가 없으면 비우며, 진행은 텍스트로 쓴다", async () => {
  const sent = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    fetchFn: async (url, init) => {
      sent.push(JSON.parse(init.body));
      return response(200, {});
    },
  });

  await notion.update("row", { parentRowId: "parent-row", progress: "1/2" });
  await notion.update("row", { parentRowId: null, progress: "" });
  assert.deepEqual(sent[0].properties, {
    "상위 이슈": { relation: [{ id: "parent-row" }] },
    진행: { rich_text: [{ type: "text", text: { content: "1/2" } }] },
  });
  assert.deepEqual(sent[1].properties, { "상위 이슈": { relation: [] }, 진행: { rich_text: [] } });
});
