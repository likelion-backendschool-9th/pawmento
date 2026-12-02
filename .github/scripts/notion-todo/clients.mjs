// Notion·GitHub REST 호출. 의존성 없이 Node 내장 fetch만 쓴다

const NOTION_API = "https://api.notion.com/v1";
// 데이터 소스(data_sources) API가 들어간 버전
const NOTION_VERSION = "2025-09-03";

// 워크플로가 읽고 쓰는 열. 기존 열의 종류가 다르면 쓰기 전에 멈춘다.
// GitHub 담당은 텍스트에서 다중 선택으로 옮기는 열이라 둘 다 받는다(#363). 머지와 열 변환 사이에 온 이벤트도 실패하지 않게 하려는 것이다
const COLUMNS = {
  "할 일": "title",
  상태: "status",
  이슈: "number",
  "GitHub 담당": ["multi_select", "rich_text"],
  라벨: "multi_select",
  파트: "multi_select",
  PR: "url",
  브랜치: "rich_text",
  마감일: "date",
  // 같은 DB의 상위 이슈 행으로 가는 관계. 상위 행에는 짝 열(서브 이슈)이 자동으로 생긴다 (#393)
  "상위 이슈": "relation",
  진행: "rich_text",
};

// 누락 시 만들 수 있는 일반 열의 종류별 설정 (#405)
const COLUMN_DEFAULTS = {
  number: { format: "number" },
  multi_select: { options: [] },
  url: {},
  date: {},
  rich_text: {},
};

function columnsToCreate(properties, { allowCreation = false } = {}) {
  const additions = {};
  const problems = [];
  let blocked = false;
  for (const [name, types] of Object.entries(COLUMNS)) {
    const allowed = [types].flat();
    const exists = Object.hasOwn(properties, name);
    const actual = properties[name]?.type;
    if (allowed.includes(actual)) continue;

    problems.push(`${name}(${allowed.join("|")}): ${exists ? (actual ?? "종류 없음") : "없음"}`);
    const [newType] = allowed;
    if (allowCreation && !exists && Object.hasOwn(COLUMN_DEFAULTS, newType)) {
      additions[name] = { [newType]: COLUMN_DEFAULTS[newType] };
    } else {
      blocked = true;
    }
  }
  if (blocked) throw new Error(`할 일 DB 열이 맞지 않습니다 — ${problems.join(", ")}`);
  return additions;
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// 429(요청 한도)와 5xx는 Retry-After만큼 기다렸다가 3번까지 다시 보낸다.
// 만들기 요청은 5xx여도 서버에서는 만들어졌을 수 있어 retryServerErrors: false로 다시 보내지 않는다.
// 429는 처리 전에 거절된 것이라 다시 보내도 된다
export async function requestJson(fetchFn, url, init, { retries = 3, retryServerErrors = true, wait = sleep } = {}) {
  for (let attempt = 0; ; attempt++) {
    const res = await fetchFn(url, init);
    if (res.ok) return res.status === 204 ? null : res.json();
    const retryable = res.status === 429 || (retryServerErrors && res.status >= 500);
    if (!retryable || attempt >= retries) {
      // 응답 본문에는 토큰이 없다. 실패 원인을 Actions 로그에서 보도록 남긴다
      throw new Error(`${init.method ?? "GET"} ${url} → ${res.status} ${await res.text()}`);
    }
    await wait(Number(res.headers.get("retry-after") ?? 1) * 1000);
  }
}

const text = (value) => (value ? [{ type: "text", text: { content: value } }] : []);

// Notion 다중 선택 옵션 이름에는 쉼표를 쓸 수 없다. 처음 쓰는 이름은 Notion이 옵션을 새로 만든다
const options = (names) => [...new Set(names.map((name) => name.replace(/\s*,\s*/g, " ").trim()))].map((name) => ({ name }));

// 담당자 태그 이름(#363-S4). 이모지 표(저장소 Variable NOTION_ASSIGNEE_EMOJI)에 있으면 `🦔 isle-blu`처럼 붙인다
export function assigneeTag(login, emoji = {}) {
  return Object.hasOwn(emoji, login) ? `${emoji[login]} ${login}` : login;
}

// assigneeType: GitHub 담당 열의 실제 종류. 아직 텍스트면 태그를 쉼표로 이어 쓴다
function toProperties(fields, emoji, assigneeType) {
  const props = {};
  if (fields.title !== undefined) props["할 일"] = { title: text(fields.title) };
  if (fields.status) props["상태"] = { status: { name: fields.status } };
  if (fields.number !== undefined) props["이슈"] = { number: fields.number };
  if (fields.assignees) {
    const tags = fields.assignees.map((login) => assigneeTag(login, emoji));
    props["GitHub 담당"] =
      assigneeType === "rich_text" ? { rich_text: text(tags.join(", ")) } : { multi_select: options(tags) };
  }
  if (fields.labels) props["라벨"] = { multi_select: options(fields.labels) };
  if (fields.parts) props["파트"] = { multi_select: options(fields.parts) };
  if (fields.prUrl !== undefined) props["PR"] = { url: fields.prUrl };
  if (fields.branch !== undefined) props["브랜치"] = { rich_text: text(fields.branch) };
  if (fields.date !== undefined) props["마감일"] = { date: fields.date ? { start: fields.date } : null };
  // parentRowId: 상위 이슈 행 id. null이면 관계를 비운다. sync.mjs가 상위 이슈 번호(fields.parent)로 찾아 넣는다
  if (fields.parentRowId !== undefined) {
    props["상위 이슈"] = { relation: fields.parentRowId ? [{ id: fields.parentRowId }] : [] };
  }
  if (fields.progress !== undefined) props["진행"] = { rich_text: text(fields.progress) };
  return props;
}

function toRow(page) {
  const props = page.properties;
  return {
    id: page.id,
    createdTime: page.created_time,
    number: props["이슈"]?.number ?? null,
    status: props["상태"]?.status?.name ?? null,
    parts: (props["파트"]?.multi_select ?? []).map((option) => option.name),
  };
}

// assigneeEmoji: GitHub 아이디 → 이모지 표. 없으면 아이디만 쓴다
export function createNotion({ token, dataSourceId, assigneeEmoji = {}, fetchFn = fetch }) {
  const call = (method, path, body, options) =>
    requestJson(
      fetchFn,
      `${NOTION_API}${path}`,
      {
        method,
        headers: {
          Authorization: `Bearer ${token}`,
          "Notion-Version": NOTION_VERSION,
          "Content-Type": "application/json",
        },
        body: body ? JSON.stringify(body) : undefined,
      },
      options,
    );

  async function query(filter) {
    const rows = [];
    let cursor;
    do {
      const page = await call("POST", `/data_sources/${dataSourceId}/query`, {
        filter,
        page_size: 100,
        start_cursor: cursor,
      });
      rows.push(...page.results.map(toRow));
      cursor = page.has_more ? page.next_cursor : undefined;
    } while (cursor);
    return rows;
  }

  // 열을 확인하기 전에는 다중 선택으로 쓴다
  let assigneeType = "multi_select";

  return {
    async checkSchema() {
      const path = `/data_sources/${dataSourceId}`;
      let { properties } = await call("GET", path);
      const additions = columnsToCreate(properties, { allowCreation: true });
      const missingNames = Object.keys(additions);
      if (missingNames.length > 0) {
        try {
          await call("PATCH", path, { properties: additions }, { retryServerErrors: false });
        } catch (error) {
          throw new Error(`할 일 DB 열을 만들지 못했습니다 (${missingNames.join(", ")}) — ${error.message}`, { cause: error });
        }
        const confirmed = await call("GET", path);
        columnsToCreate(confirmed.properties);
        const replaced = Object.keys(COLUMNS).filter(
          (name) => properties[name]?.id !== undefined && properties[name].id !== confirmed.properties[name].id,
        );
        if (replaced.length > 0) throw new Error(`할 일 DB의 기존 열 ID가 바뀌었습니다 — ${replaced.join(", ")}`);
        properties = confirmed.properties;
      }
      assigneeType = properties["GitHub 담당"].type;
    },
    async findRow(number) {
      const rows = await query({ property: "이슈", number: { equals: number } });
      return rows[0] ?? null;
    },
    async rowsByNumber() {
      const rows = await query({ property: "이슈", number: { is_not_empty: true } });
      return new Map(rows.map((row) => [row.number, row]));
    },
    // 두 실행(이벤트와 수동 채우기 등)이 동시에 "행 없음"으로 보고 각각 만들 수 있다.
    // 만든 뒤 같은 이슈 번호의 행 중 가장 먼저 만든 행이 방금 만든 행이 아니면, 방금 만든 행만 휴지통으로 보낸다.
    // 다른 행(팀원이 직접 만든 행 포함)은 건드리지 않는다. 겹친 실행들이 모두 같은 기준(만든 시각, 그다음 id)으로
    // 가장 먼저 만든 행을 고르므로 그 행 하나는 남는다. 정리했으면 1, 아니면 0
    async create(fields, issueUrl) {
      const created = await call(
        "POST",
        "/pages",
        {
          parent: { type: "data_source_id", data_source_id: dataSourceId },
          properties: toProperties(fields, assigneeEmoji, assigneeType),
          children: [
            {
              object: "block",
              type: "paragraph",
              paragraph: {
                rich_text: [
                  ...text("이슈: "),
                  { type: "text", text: { content: `#${fields.number}`, link: { url: issueUrl } } },
                ],
              },
            },
          ],
        },
        { retryServerErrors: false },
      );
      const rows = await query({ property: "이슈", number: { equals: fields.number } });
      const first = rows.sort((a, b) => a.createdTime.localeCompare(b.createdTime) || a.id.localeCompare(b.id))[0];
      // 방금 만든 행이 아직 조회되지 않으면(검색 반영 지연) 정리하지 않는다
      if (!first || first.id === created.id || !rows.some((row) => row.id === created.id)) return 0;
      await call("PATCH", `/pages/${created.id}`, { in_trash: true });
      return 1;
    },
    update(id, fields) {
      return call("PATCH", `/pages/${id}`, { properties: toProperties(fields, assigneeEmoji, assigneeType) });
    },
    trash(id) {
      return call("PATCH", `/pages/${id}`, { in_trash: true });
    },
  };
}

export function createGitHub({ token, repo, fetchFn = fetch }) {
  const call = (method, path) =>
    requestJson(fetchFn, `https://api.github.com${path}`, {
      method,
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
      },
    });

  async function all(path) {
    const items = [];
    for (let page = 1; ; page++) {
      const batch = await call("GET", `${path}${path.includes("?") ? "&" : "?"}per_page=100&page=${page}`);
      items.push(...batch);
      if (batch.length < 100) return items;
    }
  }

  return {
    // 이슈가 없거나(404) 다른 저장소로 옮겨져 리디렉션된 경우 null. fetch는 301을 따라가므로 응답을 대조한다
    async issue(number) {
      try {
        const issue = await call("GET", `/repos/${repo}/issues/${number}`);
        const sameRepo =
          issue.repository_url?.toLowerCase() === `https://api.github.com/repos/${repo}`.toLowerCase() &&
          issue.number === number;
        return sameRepo ? issue : null;
      } catch (error) {
        if (String(error.message).includes("→ 404")) return null;
        throw error;
      }
    },
    pull: (number) => call("GET", `/repos/${repo}/pulls/${number}`),
    openPulls: () => all(`/repos/${repo}/pulls?state=open`),
    allPulls: () => all(`/repos/${repo}/pulls?state=all`),
    // 이슈 목록 API는 PR도 함께 돌려준다
    allIssues: async () => (await all(`/repos/${repo}/issues?state=all`)).filter((item) => !item.pull_request),
    async removeLabel(number, name) {
      try {
        await call("DELETE", `/repos/${repo}/issues/${number}/labels/${encodeURIComponent(name)}`);
      } catch (error) {
        // 라벨이 붙어 있지 않으면 404다
        if (!String(error.message).includes("→ 404")) throw error;
      }
    },
  };
}
