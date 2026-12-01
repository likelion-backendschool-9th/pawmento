// notion-todo 워크플로의 진입점. 이벤트 하나를 받아 할 일 DB 행 하나를 맞춘다 (#340).
// 수동 실행(workflow_dispatch)이면 행이 없는 이슈는 만들고, 이미 있는 행은 라벨·담당·파트를 맞춘다 (#363).
// 서브 이슈의 이벤트는 상위 이슈 행의 진행과 상태도 맞춘다 (#393).
import { readFile } from "node:fs/promises";

import { createGitHub, createNotion } from "./clients.mjs";
import {
  hasClosedTeamPr,
  isTeamPr,
  issueNumberOfPr,
  latestMergedPr,
  latestReviewPr,
  parentNumberOf,
  planBackfill,
  planIssueEvent,
  planParent,
  planPrEvent,
  planRefresh,
  prGroup,
  startedParents,
  WORKING_LABEL,
} from "./rules.mjs";

const env = process.env;
const notice = (message) => console.log(`::notice::${message}`);

// Notion 요청 한도(초당 3회 안팎)를 넘지 않게 수동 실행에서는 행마다 쉰다
const BACKFILL_DELAY_MS = 400;

// 상위 이슈 번호(fields.parent)를 관계 열에 쓸 상위 행 id(parentRowId)로 바꾼다(#393-S1). 상위 이슈가 없으면 관계를 비운다.
// 상위 이슈 행이 아직 없으면 관계는 그대로 두고, 그 서브 이슈의 다음 이벤트나 수동 실행이 잇는다
// rowIdOf: 이슈 번호 → 행 id. 행이 없으면 undefined
async function withParentRow(fields, rowIdOf) {
  if (fields.parent === undefined) return fields;
  const { parent, ...rest } = fields;
  const id = parent === null ? null : await rowIdOf(parent);
  return id === undefined ? rest : { ...rest, parentRowId: id };
}

const rowIdIn = (notion) => async (number) => (await notion.findRow(number))?.id;

async function apply({ notion, github, plan, row, issue }) {
  if (plan.op === "create") {
    if (!plan.fields.status) return "건너뜀";
    const duplicate = await notion.create(await withParentRow(plan.fields, rowIdIn(notion)), issue.html_url);
    return duplicate ? "이미 있는 행이 있어 방금 만든 행을 정리함" : "추가";
  }
  if (plan.op === "update") {
    await notion.update(row.id, await withParentRow(plan.fields, rowIdIn(notion)));
    return "갱신";
  }
  if (plan.op === "trash") {
    // 되돌릴 수 없는 작업이라, 판단한 뒤 그사이 다시 열렸는지 한 번 더 본다
    const latest = await github.issue(issue.number);
    if (!latest || latest.state !== "closed" || latest.state_reason === "completed") return "상태가 바뀌어 휴지통 취소";
    await notion.trash(row.id);
    return "휴지통";
  }
  return "변경 없음";
}

// 이번 이벤트를 반영한 뒤의 행 상태. 휴지통으로 보냈거나 만들지 않았으면 null
function statusAfter(plan, row) {
  if (plan.op === "trash") return null;
  return plan.fields?.status ?? row?.status ?? null;
}

// 서브 이슈의 이벤트에서 상위 이슈 행의 진행과 상태를 맞춘다(#393-S2·S3).
// 이 실행은 상위 이슈의 묶음(#377) 밖에서 돌아 상위 이슈의 이벤트와 겹칠 수 있다. 그래서 쓰기 직전에 상위 이슈를 다시 조회해
// 닫혔으면 상태를 건드리지 않는다. 조회한 뒤에 닫히면 그 닫힘 이벤트는 작업을 새로 띄워 돌므로, 이 실행이 쓴 뒤에 완료를 쓴다
async function syncParent({ notion, github }, child, childStatus) {
  const number = parentNumberOf(child);
  if (!number) return "";
  const parentIssue = await github.issue(number);
  if (!parentIssue) return "";
  const parentRow = await notion.findRow(number);
  const fields = planParent({ parentIssue, parentRow, childStatus });
  if (!fields) return `, 상위 #${number}은 행이 없어 건너뜀`;
  await notion.update(parentRow.id, fields);
  return `, 상위 #${number} 진행 ${fields.progress || "없음"}`;
}

// 이벤트 payload는 이벤트가 생긴 순간의 값이다. 실행이 늦거나 다시 실행되면 지금과 다를 수 있어
// 이슈와 PR은 항상 다시 조회해서 판단한다
async function onIssue(event, ctx) {
  const { notion, github, repo } = ctx;
  const { action } = event;
  // 본문만 고친 edited는 행 값이 바뀌지 않는다
  if (action === "edited" && !event.changes?.title) return "변경 없음";

  const issue = await github.issue(event.issue.number);
  if (!issue) return `#${event.issue.number}: 다른 저장소로 옮겨졌거나 없어 건너뜀`;
  await ctx.ready();
  const row = await notion.findRow(issue.number);
  const openPr = latestReviewPr(await github.openPulls(), issue.number, repo);
  // 닫힌 PR 기록은 행을 만들 때와 다시 열 때만 필요하다. 전체 PR 목록을 받아야 해서 그때만 조회한다
  const allPrs = !row || action === "reopened" ? await github.allPulls() : [];
  const hasClosedPr = hasClosedTeamPr(allPrs, issue.number, repo);
  const mergedPr = latestMergedPr(allPrs, issue.number, repo);
  const rerun = Number(env.GITHUB_RUN_ATTEMPT ?? 1) > 1;
  const plan = planIssueEvent({ action, issue, labelName: event.label?.name, row, openPr, hasClosedPr, mergedPr, rerun });
  const result = await apply({ ...ctx, plan, row, issue });
  if (plan.removeWorkingLabel) {
    // Notion에 쓰는 사이 이슈가 다시 열렸으면 그 이슈의 작업 중 라벨을 떼지 않는다
    const latest = await github.issue(issue.number);
    if (latest?.state === "closed" && latest.state_reason === "completed") {
      await github.removeLabel(issue.number, WORKING_LABEL);
    }
  }
  return `#${issue.number} ${result}${await syncParent(ctx, issue, statusAfter(plan, row))}`;
}

const closedPrExists = async (github, number, repo) => hasClosedTeamPr(await github.allPulls(), number, repo);

async function onPullRequest(event, ctx) {
  const { notion, github, repo } = ctx;
  const { action } = event;
  // 본문만 고친 edited는 이슈 연결이 바뀌지 않는다
  if (action === "edited" && !event.changes?.title) return "변경 없음";

  const pr = await github.pull(event.pull_request.number);
  if (!isTeamPr(pr, repo)) return `PR #${pr.number}: 포크에서 온 PR이라 건너뜀`;
  // 기다리는 사이 제목이 바뀌어 다른 이슈에 연결됐으면, 그 이슈의 묶음에서 도는 제목 변경(edited) 이벤트가 반영한다 (#377)
  if (env.NOTION_TODO_GROUP && prGroup(pr) !== env.NOTION_TODO_GROUP) {
    return `PR #${pr.number}: 기다리는 사이 연결된 이슈가 바뀌어 건너뜀`;
  }
  const number = issueNumberOfPr({ headRef: pr.head.ref, title: pr.title });
  if (!number) return `PR #${pr.number}: 연결된 이슈가 없어 건너뜀`;

  const issue = await github.issue(number);
  if (!issue || issue.pull_request) return `PR #${pr.number}: #${number} 이슈가 없어 건너뜀`;

  await ctx.ready();
  const row = await notion.findRow(number);
  const otherOpenPr = latestReviewPr(await github.openPulls(), number, repo, { except: pr.number });
  const hasClosedPr = !row && (await closedPrExists(github, number, repo));
  const plan = planPrEvent({ action, pr, issue, row, otherOpenPr, hasClosedPr });
  const result = await apply({ ...ctx, plan, row, issue });
  return `PR #${pr.number} → #${number} ${result}${await syncParent(ctx, issue, statusAfter(plan, row))}`;
}

// 행이 없는 이슈는 새로 만들고(#340-S9), 이미 있는 행은 라벨·담당·파트·상위 이슈·진행을 GitHub 값에 맞춘다(#363-S3, #393-S5).
// 이번 실행에서 새로 만든 상위 이슈 행은 아래 rows에 없어서, 그 서브 이슈의 관계는 다음 실행이나 이벤트에서 잇는다
async function backfill({ notion, github, repo, ready }) {
  await ready();
  const [rows, issues, prs] = await Promise.all([notion.rowsByNumber(), github.allIssues(), github.allPulls()]);
  const started = startedParents(issues, prs, repo);
  const rowIdOf = (number) => rows.get(number)?.id;
  let added = 0;
  let refreshed = 0;
  for (const issue of issues.sort((a, b) => a.number - b.number)) {
    const row = rows.get(issue.number);
    const options = { subIssueStarted: started.has(issue.number) };
    if (row) {
      await notion.update(row.id, await withParentRow(planRefresh(issue, prs, repo, row, options), rowIdOf));
      refreshed++;
    } else {
      const fields = planBackfill(issue, prs, repo, options);
      if (!fields) continue;
      await notion.create(await withParentRow(fields, rowIdOf), issue.html_url);
      added++;
    }
    await new Promise((resolve) => setTimeout(resolve, BACKFILL_DELAY_MS));
  }
  return `이슈 ${issues.length}개 중 ${added}개 추가, ${refreshed}개 라벨·담당·파트·상위 이슈·진행 맞춤`;
}

// 저장소 Variable NOTION_ASSIGNEE_EMOJI: {"GitHub 아이디": "이모지"}. 없거나 형식이 틀리면 아이디만 쓴다
function assigneeEmojiOf(raw) {
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) return parsed;
  } catch {
    // 아래에서 알린다
  }
  console.log("::warning::NOTION_ASSIGNEE_EMOJI가 JSON 객체가 아니라 이모지 없이 아이디만 씁니다");
  return {};
}

async function main() {
  // 토큰이나 DB가 정해지지 않은 저장소(포크 등)에서는 실패로 표시하지 않고 건너뛴다
  if (!env.NOTION_TOKEN || !env.NOTION_TODO_DATA_SOURCE_ID) {
    notice("NOTION_TOKEN 또는 NOTION_TODO_DATA_SOURCE_ID가 없어 Notion 반영을 건너뜁니다");
    return;
  }

  const repo = env.GITHUB_REPOSITORY;
  const notion = createNotion({
    token: env.NOTION_TOKEN,
    dataSourceId: env.NOTION_TODO_DATA_SOURCE_ID,
    assigneeEmoji: assigneeEmojiOf(env.NOTION_ASSIGNEE_EMOJI),
  });
  const ctx = {
    repo,
    notion,
    github: createGitHub({ token: env.GITHUB_TOKEN, repo }),
    // 건너뛸 이벤트(포크 PR, 연결 없는 PR 등)에서는 Notion을 부르지 않도록, Notion을 처음 쓰기 직전에 열을 확인한다
    ready: () => notion.checkSchema(),
  };

  const event = JSON.parse(await readFile(env.GITHUB_EVENT_PATH, "utf8"));
  const handlers = {
    issues: () => onIssue(event, ctx),
    pull_request_target: () => onPullRequest(event, ctx),
    workflow_dispatch: () => backfill(ctx),
  };
  const handler = handlers[env.GITHUB_EVENT_NAME];
  if (!handler) throw new Error(`처리하지 않는 이벤트: ${env.GITHUB_EVENT_NAME}`);
  notice(await handler());
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
