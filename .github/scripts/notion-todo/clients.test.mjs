import assert from "node:assert/strict";
import { test } from "node:test";

import { createNotion, requestJson } from "./clients.mjs";

const response = (status, body, headers = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json", ...headers } });

const schemaUrl = "https://api.notion.com/v1/data_sources/ds";
const relation = (id, partnerId, dataSourceId = "ds") => ({
  id,
  type: "relation",
  relation: { data_source_id: dataSourceId, type: "dual_property", dual_property: { synced_property_id: partnerId } },
});
const parentRelation = relation("parent-rel", "child-rel");
const childRelation = relation("child-rel", "parent-rel");
const relations = { "상위 이슈": parentRelation, "서브 이슈": childRelation };
const title = { id: "title", type: "title" };
const baseColumns = {
  "할 일": title,
  상태: { id: "status", type: "status" },
};
const withoutRelations = {
  ...baseColumns,
  이슈: { type: "number" },
  "GitHub 담당": { type: "rich_text" },
  라벨: { type: "multi_select" },
  파트: { type: "multi_select" },
  PR: { type: "url" },
  브랜치: { type: "rich_text" },
  마감일: { type: "date" },
  진행: { type: "rich_text" },
};
const fullSchema = { ...withoutRelations, ...relations };
const schemaResponse = (properties) => response(200, { properties });
const success = () => response(200, {});

function schemaCheck(...replies) {
  const requests = [];
  const notion = createNotion({
    token: "fake-notion",
    dataSourceId: "ds",
    fetchFn: async (url, init) => {
      assert.equal(url, schemaUrl);
      requests.push(init.body ? [init.method, JSON.parse(init.body)] : [init.method]);
      assert.ok(replies.length, `예상 밖 요청 ${init.method} ${url}`);
      return replies.shift();
    },
  });
  return { requests, checkSchema: notion.checkSchema };
}

const statusOptions = [
  { name: "🥚 대기", group: "To-do" },
  { name: "🐕 산책 중", group: "In progress" },
  { name: "👀 리뷰 중", group: "In progress" },
  { name: "🦴 완료", group: "Complete" },
];
const statusColumn = (entries) => ({
  id: "status",
  type: "status",
  status: {
    options: entries.map(({ name }, index) => ({ name, id: String(index) })),
    groups: ["To-do", "In progress", "Complete"].map((name) => ({
      name,
      option_ids: entries.flatMap(({ group }, index) => group === name ? [String(index)] : []),
    })),
  },
});
const relationAddition = { relation: { data_source_id: "ds", type: "dual_property", dual_property: {} } };

test("#340-S1 할 일 DB에 종류가 다른 열이 있으면 쓰기 전에 알리고 멈춘다 (고침 #405: 누락 열은 자동 생성)", async () => {
  const { 이슈: issue, ...initial } = fullSchema;
  const { requests, checkSchema } = schemaCheck(schemaResponse({ ...initial, 상태: { type: "select" } }));

  await assert.rejects(checkSchema(), /상태\(status\): select, 이슈\(number\): 없음/);
  assert.deepEqual(requests, [["GET"]]);
});

test("#405-S1 빠진 일반 열만 한 요청으로 만들고 확인하며 다시 실행해도 추가하지 않는다", async () => {
  const initial = { ...baseColumns, ...relations, 우선순위: { id: "priority", type: "select" } };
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
  const confirmed = { ...initial, ...created };
  const { requests, checkSchema } = schemaCheck(
    schemaResponse(initial), success(), schemaResponse(confirmed), schemaResponse(confirmed),
  );

  await checkSchema();
  await checkSchema();
  assert.deepEqual(requests, [["GET"], ["PATCH", { properties: additions }], ["GET"], ["GET"]]);
});

test("#405-S2 새 상태 열에는 동기화에서 쓰는 네 이름과 그룹이 있어야 한다", async () => {
  const { 상태: previousStatus, ...initial } = fullSchema;
  const cases = [
    { entries: [...statusOptions, { name: "보류", group: "To-do" }] },
    { entries: [{ name: "Not started", group: "To-do" }], error: /🥚 대기.*🐕 산책 중.*👀 리뷰 중.*🦴 완료/ },
    {
      entries: [...statusOptions.slice(0, 3), { name: "🦴 완료", group: "To-do" }],
      error: /🦴 완료\(Complete\): To-do/,
    },
  ];
  for (const { entries, error } of cases) {
    const { requests, checkSchema } = schemaCheck(
      schemaResponse(initial), success(), schemaResponse({ ...initial, 상태: statusColumn(entries) }),
    );

    if (error) await assert.rejects(checkSchema(), error);
    else await checkSchema();
    assert.deepEqual(requests, [["GET"], ["PATCH", { properties: { 상태: { status: { options: statusOptions } } } }], ["GET"]]);
  }
});

test("#405-S3 새 양방향 관계의 짝 열만 ID로 이름을 맞춘다", async () => {
  const { 진행: progress, ...initial } = withoutRelations;
  const withGeneratedName = { ...withoutRelations, "상위 이슈": parentRelation, "관련 항목": childRelation };
  const creation = ["PATCH", { properties: { "상위 이슈": relationAddition, 진행: { rich_text: {} } } }];
  const rename = ["PATCH", { properties: { "child-rel": { name: "서브 이슈" } } }];
  const cases = [
    { after: fullSchema },
    { after: withGeneratedName, renamed: fullSchema },
    { after: withGeneratedName, renamed: withGeneratedName, error: /실제: 관련 항목 \(ID child-rel\)/ },
    { after: { ...withGeneratedName, "서브 이슈": { type: "rich_text" } }, error: /이름을 사용 중이거나 기존 열/ },
    { before: { ...initial, "관련 항목": childRelation }, after: withGeneratedName, error: /이름을 사용 중이거나 기존 열/ },
    {
      after: { ...withoutRelations, "상위 이슈": parentRelation },
      error: /짝 ID child-rel.*짝 열을 하나로 식별할 수 없음/,
    },
  ];
  for (const { before = initial, after, renamed, error } of cases) {
    const renameReplies = renamed ? [success(), schemaResponse(renamed)] : [];
    const { requests, checkSchema } = schemaCheck(schemaResponse(before), success(), schemaResponse(after), ...renameReplies);
    if (error) await assert.rejects(checkSchema(), error);
    else await checkSchema();
    assert.deepEqual(requests, [["GET"], creation, ["GET"], ...(renamed ? [rename, ["GET"]] : [])]);
  }
});

test("#405-S4 제목 열의 이름이 다르면 빠진 일반 열이 있어도 생성을 멈춘다", async () => {
  const { "할 일": previousTitle, 진행: progress, ...initial } = fullSchema;
  const { requests, checkSchema } = schemaCheck(schemaResponse({ ...initial, 이름: title }));

  await assert.rejects(checkSchema(), /id title의 이름은 할 일이어야 합니다\. 실제: 이름/);
  assert.deepEqual(requests, [["GET"]]);
});

test("#405-S5 기존 관계의 이름·대상·짝이 충돌하면 스키마를 고치지 않는다", async () => {
  const { 진행: progress, ...initial } = withoutRelations;
  const cases = [
    { columns: { "서브 이슈": { type: "rich_text" } }, error: /상위 이슈 없이 서브 이슈 이름을 사용 중/ },
    { columns: { "서브 이슈": childRelation }, error: /상위 이슈 없이 서브 이슈 이름을 사용 중/ },
    {
      columns: { "상위 이슈": parentRelation, "관련 항목": childRelation, "서브 이슈": relation("other", "parent-rel") },
      error: /실제: 관련 항목 \(ID child-rel\)/,
    },
    {
      columns: { ...relations, "서브 이슈": relation("child-rel", "parent-rel", "other-ds") },
      error: /기대: 데이터 소스 ds.*실제:.*서브 이슈.*대상 other-ds/,
    },
    {
      columns: { ...relations, "서브 이슈": relation("child-rel", "other-rel") },
      error: /기대:.*실제:.*서브 이슈.*짝 ID other-rel/,
    },
    {
      columns: { ...relations, "상위 이슈": { ...parentRelation, relation: { type: "single_property", data_source_id: "ds" } } },
      error: /기대:.*실제:.*single_property/,
    },
  ];
  for (const { columns, error } of cases) {
    const { requests, checkSchema } = schemaCheck(schemaResponse({ ...initial, ...columns }));
    await assert.rejects(checkSchema(), error);
    assert.deepEqual(requests, [["GET"]], String(error));
  }
});

test("#405-S6 생성 실패나 재조회에서 어긋난 열을 발견하면 이유를 알리고 멈춘다", async () => {
  const { 진행: progress, ...initial } = fullSchema;
  const creation = ["PATCH", { properties: { 진행: { rich_text: {} } } }];
  const rename = ["PATCH", { properties: { "child-rel": { name: "서브 이슈" } } }];
  for (const httpStatus of [400, 403, 404, 502]) {
    const apiError = { message: `테스트 오류 ${httpStatus} fake-notion` };
    const apiFailure = () => response(httpStatus, apiError, { "Retry-After": "0" });
    const cases = [
      {
        replies: [schemaResponse(initial), apiFailure()],
        expected: [["GET"], creation],
        stage: /열을 만들지 못했습니다 \(진행\)/,
      },
      {
        replies: [
          schemaResponse(withoutRelations), success(),
          schemaResponse({ ...withoutRelations, "상위 이슈": parentRelation, "관련 항목": childRelation }), apiFailure(),
        ],
        expected: [["GET"], ["PATCH", { properties: { "상위 이슈": relationAddition } }], ["GET"], rename],
        stage: /짝 열 이름을 맞추지 못했습니다 \(상위 이슈의 짝 관련 항목 \(ID child-rel\) → 서브 이슈\)/,
      },
    ];
    for (const { replies, expected, stage } of cases) {
      const { requests, checkSchema } = schemaCheck(...replies);
      await assert.rejects(checkSchema(), (error) => {
        assert.match(error.message, stage);
        assert.ok(error.message.includes(`PATCH ${schemaUrl} → ${httpStatus} {"message":"테스트 오류 ${httpStatus} [가림]"}`));
        assert.doesNotMatch(error.message, /fake-notion|Authorization/);
        return true;
      });
      assert.deepEqual(requests, expected, `${stage} ${httpStatus}`);
    }
  }

  const rechecks = [
    { after: initial, error: /진행\(rich_text\): 없음/ },
    { after: { ...fullSchema, 상태: { id: "replaced", type: "status" } }, error: /기존 열 ID가 바뀌었습니다 — 상태/ },
  ];
  for (const { after, error } of rechecks) {
    const { requests, checkSchema } = schemaCheck(schemaResponse(initial), success(), schemaResponse(after));
    await assert.rejects(checkSchema(), error);
    assert.deepEqual(requests, [["GET"], creation, ["GET"]]);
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
  const sent = [];
  const notion = createNotion({
    token: "t",
    dataSourceId: "ds",
    assigneeEmoji: { "isle-blu": "🦔" },
    fetchFn: async (url, init) => {
      if (init.method === "GET") return schemaResponse(fullSchema);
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
