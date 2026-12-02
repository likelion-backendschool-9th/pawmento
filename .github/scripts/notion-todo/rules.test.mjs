import assert from "node:assert/strict";
import { test } from "node:test";

import {
  concurrencyGroup,
  issueNumberOfPr,
  latestReviewPr,
  planBackfill,
  planIssueEvent,
  planParent,
  planPrEvent,
  planRefresh,
  prGroup,
  startedParents,
  STATUS,
  WORKING_LABEL,
} from "./rules.mjs";

const REPO = "o/r";
const issue = (overrides = {}) => ({
  number: 340,
  title: "Chore: 이슈·PR 상태를 Notion 할 일 DB에 자동 반영",
  state: "open",
  state_reason: null,
  closed_at: null,
  labels: [{ name: "chore" }],
  assignees: [{ login: "isle-blu" }],
  user: { login: "isle-blu", type: "User" },
  ...overrides,
});
const pr = (overrides = {}) => ({
  number: 341,
  title: "Chore: Notion 할 일 동기화 워크플로",
  draft: false,
  state: "open",
  merged_at: null,
  html_url: `https://github.com/${REPO}/pull/${overrides.number ?? 341}`,
  head: { ref: "feature/#340-notion-todo-sync", repo: { full_name: REPO } },
  ...overrides,
});
const row = (status, parts = []) => ({ id: "row", number: 340, status, parts });
const closedIssue = (reason, closedAt = "2026-11-30T16:30:00Z") =>
  issue({ state: "closed", state_reason: reason, closed_at: closedAt });

test("#340-S1 이슈를 열면 제목 유형을 떼고, 담당자에 연 사람을 더하고, Docs: 제목이면 문서 파트를 넣은 대기 행을 만든다", () => {
  // meta.yml이 담당자·라벨을 붙이기 전에 돈 경우다. meta.yml은 기존 담당자를 두고 연 사람을 더한다
  const plan = planIssueEvent({
    action: "opened",
    issue: issue({
      title: "Docs: 배포 문서 정리",
      labels: [],
      assignees: [{ login: "jangabc3" }],
      user: { login: "lakesole", type: "User" },
    }),
    row: null,
  });

  assert.equal(plan.op, "create");
  assert.deepEqual(plan.fields, {
    title: "배포 문서 정리",
    number: 340,
    assignees: ["jangabc3", "lakesole"],
    labels: ["documentation"],
    parts: ["문서"],
    status: STATUS.TODO,
  });
});

test("#340-S2 제목·담당자·라벨이 바뀌면 GitHub 값대로 맞추되, 더할 파트가 없으면 파트를 보내지 않고 상태는 그대로 둔다", () => {
  const edited = planIssueEvent({
    action: "edited",
    // 파트와 상관없는 라벨(constructor처럼 객체 속성 이름과 같은 것 포함)은 무시한다
    issue: issue({ title: "Feat: 새 제목", labels: [{ name: "backend" }, { name: "constructor" }, { name: "chore" }] }),
    row: row(STATUS.DOING, ["기획"]),
  });
  assert.equal(edited.fields.title, "새 제목");
  assert.deepEqual(edited.fields.parts, ["기획", "백엔드"]);
  assert.equal(edited.fields.status, undefined);

  // 담당자를 모두 해제하면 연 사람으로 다시 채우지 않고, 리뷰 PR이 있어도 PR 이벤트가 적은 링크를 바꾸지 않는다
  const unassigned = planIssueEvent({
    action: "unassigned",
    issue: issue({ assignees: [] }),
    row: row(STATUS.REVIEW, ["기획"]),
    openPr: pr({ number: 343 }),
  });
  assert.deepEqual(unassigned.fields, {
    title: "이슈·PR 상태를 Notion 할 일 DB에 자동 반영",
    number: 340,
    assignees: [],
    labels: ["chore"],
  });

  // 지난 opened 실행을 다시 돌리면 meta.yml 규칙을 미리 적용하지 않는다
  const rerun = planIssueEvent({ action: "opened", issue: issue({ assignees: [] }), row: row(STATUS.TODO), rerun: true });
  assert.deepEqual(rerun.fields.assignees, []);
});

test("#340-S3 작업 중 라벨을 붙이면 산책 중으로 옮기고, 리뷰 중은 되돌리지 않으며, 이미 뗀 라벨의 늦은 이벤트는 무시한다", () => {
  const labeled = (current, labels = [{ name: WORKING_LABEL }]) =>
    planIssueEvent({ action: "labeled", labelName: WORKING_LABEL, issue: issue({ labels }), row: row(current) });

  assert.equal(labeled(STATUS.TODO).fields.status, STATUS.DOING);
  assert.equal(labeled(STATUS.REVIEW).fields.status, null);
  assert.equal(labeled(STATUS.TODO, []).fields.status, undefined);
});

test("#340-S4 PR의 이슈 번호는 유형/#번호- 형식의 브랜치에서 찾고, 아니면 제목의 (#번호)에서 찾는다", () => {
  assert.equal(issueNumberOfPr({ headRef: "feature/#340-notion-todo-sync", title: "" }), 340);
  assert.equal(issueNumberOfPr({ headRef: "refactor/#305-map-sync", title: "Test: … (#999)" }), 305);
  assert.equal(issueNumberOfPr({ headRef: "feature/fix-#12-typo", title: "Fix: 오타 (#280, PR 3/4)" }), 280);
  assert.equal(issueNumberOfPr({ headRef: "feature/jpa-naming", title: "Refactor: 컬럼명 #12 정리" }), null);
  // 번호 뒤에 -가 없는 브랜치는 형식이 아니므로 제목을 본다. 닫히지 않은 (#번호는 참조가 아니다
  assert.equal(issueNumberOfPr({ headRef: "feature/#42", title: "Fix: 오타 (#340)" }), 340);
  assert.equal(issueNumberOfPr({ headRef: "feature/#42", title: "Fix: 오타 (#340 정리" }), null);
  // 배포·역반영 PR은 제목에 (#번호)가 있어도 이슈에 연결하지 않는다
  assert.equal(issueNumberOfPr({ headRef: "develop", title: "Merge develop into main (#340)" }), null);
});

test("#340-S4 PR을 열면 리뷰 중으로 옮기고, draft PR은 PR·브랜치만 적으며, 이미 닫힌 PR의 늦은 열림 이벤트는 무시한다", () => {
  const opened = planPrEvent({ action: "opened", pr: pr(), issue: issue(), row: row(STATUS.DOING) });
  assert.deepEqual(opened.fields, {
    prUrl: "https://github.com/o/r/pull/341",
    branch: "feature/#340-notion-todo-sync",
    status: STATUS.REVIEW,
  });

  const draft = (otherOpenPr) =>
    planPrEvent({ action: "opened", pr: pr({ draft: true }), issue: issue(), row: row(STATUS.TODO), otherOpenPr });
  assert.equal(draft(null).fields.status, null);
  assert.equal(draft(null).fields.prUrl, "https://github.com/o/r/pull/341");
  // 리뷰 PR이 이미 있으면 draft 대신 그 PR을 적는다
  assert.deepEqual(draft(pr({ number: 343, head: { ref: "feature/#340-a", repo: { full_name: REPO } } })).fields, {
    prUrl: "https://github.com/o/r/pull/343",
    branch: "feature/#340-a",
    status: STATUS.REVIEW,
  });

  const late = planPrEvent({ action: "opened", pr: pr({ state: "closed" }), issue: issue(), row: row(STATUS.TODO) });
  assert.equal(late.op, "none");
});

test("#340-S4 [권한] 포크에서 온 PR과 draft PR은 이슈의 리뷰 PR로 세지 않는다", () => {
  const fork = pr({ number: 345, head: { ref: "feature/#340-x", repo: { full_name: "someone/r" } } });
  const prs = [pr({ number: 343 }), pr({ number: 344, draft: true }), fork];

  assert.equal(latestReviewPr(prs, 340, REPO).number, 343);
  assert.equal(latestReviewPr(prs, 340, REPO, { except: 343 }), null);
});

test("#340-S5 PR이 닫히면 머지 여부와 상관없이 산책 중으로 옮기고, 다른 리뷰 PR이 남아 있으면 리뷰 중과 그 PR 링크를 유지한다", () => {
  const closed = (overrides = {}) =>
    planPrEvent({
      action: "closed",
      pr: pr({ state: "closed", merged_at: "2026-11-30T01:00:00Z" }),
      issue: issue(),
      row: row(STATUS.REVIEW),
      ...overrides,
    });

  assert.deepEqual(closed().fields, { status: STATUS.DOING });
  // 열림 실행이 이미 닫힌 PR을 읽어 건너뛰어 대기로 남은 경우도 산책 중이 된다
  assert.equal(closed({ row: row(STATUS.TODO) }).fields.status, STATUS.DOING);
  assert.deepEqual(closed({ otherOpenPr: pr({ number: 343 }) }).fields, {
    prUrl: "https://github.com/o/r/pull/343",
    branch: "feature/#340-notion-todo-sync",
    status: null,
  });
  assert.equal(closed({ issue: closedIssue("completed") }).op, "none");
  assert.equal(closed({ pr: pr({ state: "open" }) }).op, "none");
});

test("#340-S6 완료로 닫으면 한국 날짜로 완료하고 작업 중 라벨을 떼며, 그사이 다시 열린 이슈의 늦은 닫힘 이벤트는 무시한다", () => {
  const plan = planIssueEvent({ action: "closed", issue: closedIssue("completed"), row: row(STATUS.REVIEW) });
  assert.equal(plan.fields.status, STATUS.DONE);
  assert.equal(plan.fields.date, "2026-12-01");
  assert.equal(plan.removeWorkingLabel, true);

  const late = planIssueEvent({ action: "closed", issue: issue(), row: row(STATUS.DOING) });
  assert.equal(late.op, "none");
  assert.equal(late.removeWorkingLabel, undefined);
});

test("#340-S7 not planned나 duplicate로 닫으면 행을 휴지통으로 보내고 작업 중 라벨은 남긴다", () => {
  for (const reason of ["not_planned", "duplicate"]) {
    const plan = planIssueEvent({ action: "closed", issue: closedIssue(reason), row: row(STATUS.DOING) });
    assert.equal(plan.op, "trash", reason);
    assert.equal(plan.removeWorkingLabel, undefined, reason);
  }
});

test("#340-S8 다시 열면 실제 상태로 되돌린다: 리뷰 PR이 있으면 리뷰 중과 그 PR 링크, 닫힌 PR만 있으면 산책 중, 없으면 대기", () => {
  const reopened = (openPr, hasClosedPr = false) =>
    planIssueEvent({ action: "reopened", issue: issue(), row: row(STATUS.DONE), openPr, hasClosedPr });

  const withPr = reopened(pr({ number: 343 }));
  assert.equal(withPr.fields.status, STATUS.REVIEW);
  assert.equal(withPr.fields.prUrl, "https://github.com/o/r/pull/343");

  assert.equal(reopened(null, true).fields.status, STATUS.DOING);
  assert.equal(reopened(null).fields.status, STATUS.TODO);
  assert.equal(reopened(null).fields.date, null);
});

test("#340-S9 수동 채우기는 리뷰 PR이 있으면 리뷰 중, 열린 이슈에 닫힌 PR만 있으면 산책 중, 완료한 이슈는 머지한 PR과 닫은 날로 채우고 계획하지 않은 이슈는 건너뛴다", () => {
  const prs = [
    pr({ number: 341, state: "closed", merged_at: "2026-11-29T01:00:00Z" }),
    pr({ number: 342, state: "closed", merged_at: null }),
  ];

  assert.equal(planBackfill(issue(), [pr({ number: 343 })], REPO).status, STATUS.REVIEW);
  // PR 이벤트(S5)가 마지막 PR이 닫혔을 때 산책 중으로 적는 것과 같은 결과를 낸다
  const continued = planBackfill(issue({ labels: [] }), prs, REPO);
  assert.equal(continued.status, STATUS.DOING);
  assert.equal(continued.prUrl, "https://github.com/o/r/pull/341");

  const done = planBackfill(closedIssue("completed", "2026-11-29T02:00:00Z"), prs, REPO);
  assert.equal(done.status, STATUS.DONE);
  assert.equal(done.date, "2026-11-29");
  assert.equal(done.prUrl, "https://github.com/o/r/pull/341");

  assert.equal(planBackfill(closedIssue("not_planned"), prs, REPO), null);
});

test("#377-S1 같은 이슈의 이슈·PR 이벤트는 같은 이름으로 분류하고, 연결 없는 PR은 PR 번호로 분류한다 (고침 #405: 쓰기 순서는 저장소 공통 묶음이 정함)", () => {
  const prEvent = (overrides) => ({ pull_request: pr({ number: 371, head: { ref: "feature/#370-rules" }, ...overrides }) });

  assert.equal(concurrencyGroup("issues", { issue: { number: 370 } }), "issue-370");
  assert.equal(concurrencyGroup("pull_request_target", prEvent()), "issue-370");
  assert.equal(concurrencyGroup("pull_request_target", prEvent({ head: { ref: "hotfix" }, title: "Fix: 고침 (#370)" })), "issue-370");
  assert.equal(concurrencyGroup("pull_request_target", prEvent({ head: { ref: "develop" }, title: "배포 (#370)" })), "pr-371");
});

test("#377-S2 기다리는 사이 PR 제목이 바뀌어 다른 이슈에 연결되면, 다시 조회한 PR의 묶음이 지금 묶음과 달라 건너뛴다", () => {
  const queued = concurrencyGroup("pull_request_target", { pull_request: pr({ head: { ref: "patch-1" }, title: "Fix: 고침 (#377)" }) });
  const latest = pr({ head: { ref: "patch-1" }, title: "Fix: 고침 (#378)" });

  assert.equal(queued, "issue-377");
  assert.equal(prGroup(latest), "issue-378");
  // 바뀐 제목의 edited 이벤트는 새 연결과 같은 이름으로 분류된다
  assert.equal(concurrencyGroup("pull_request_target", { pull_request: latest }), prGroup(latest));
});

test("#405-S8 push와 workflow_dispatch는 둘 다 backfill로 분류한다", () => {
  assert.equal(concurrencyGroup("push", { ref: "refs/heads/develop" }), "backfill");
  assert.equal(concurrencyGroup("workflow_dispatch", {}), "backfill");
});

test("#363-S1 이슈 라벨을 라벨 열에 그대로 맞추고 작업 중은 빼며, 이슈를 열 때는 meta.yml이 붙일 유형 라벨을 미리 넣는다", () => {
  const opened = planIssueEvent({
    action: "opened",
    issue: issue({ title: "Feat: 엽서 다시 시도", labels: [{ name: "backend" }, { name: WORKING_LABEL }] }),
    row: null,
  });
  assert.deepEqual(opened.fields.labels, ["backend", "enhancement"]);

  // 라벨을 뗀 뒤의 이벤트는 GitHub 라벨 그대로 맞춘다 (meta.yml 규칙은 열기·다시 열기·제목 변경 때만)
  const unlabeled = planIssueEvent({ action: "unlabeled", issue: issue({ labels: [{ name: "bug" }] }), row: row(STATUS.DOING) });
  assert.deepEqual(unlabeled.fields.labels, ["bug"]);
});

test("#363-S2 PR 라벨로 파트를 더하고 사람이 고른 파트는 남기며, 더할 파트가 없으면 파트를 보내지 않는다", () => {
  const labeledPr = (labels, overrides = {}) => pr({ labels: labels.map((name) => ({ name })), ...overrides });

  const opened = planPrEvent({ action: "opened", pr: labeledPr(["backend", "enhancement"]), issue: issue(), row: row(STATUS.DOING, ["기획"]) });
  assert.deepEqual(opened.fields.parts, ["기획", "백엔드"]);

  const closed = planPrEvent({
    action: "closed",
    pr: labeledPr(["frontend"], { state: "closed", merged_at: "2026-11-30T01:00:00Z" }),
    issue: issue(),
    row: row(STATUS.REVIEW, ["프론트"]),
  });
  assert.equal("parts" in closed.fields, false);
});

test("#363-S3 수동 실행은 이미 있는 행의 라벨·담당을 GitHub 값으로, 파트는 연결된 팀 PR 라벨로 더하고 상태·마감일·PR 링크는 건드리지 않는다", () => {
  const prs = [
    pr({ number: 341, state: "closed", merged_at: "2026-11-29T01:00:00Z", labels: [{ name: "backend" }] }),
    pr({ number: 342, labels: [{ name: "frontend" }] }),
    // 포크 PR의 라벨은 쓰지 않는다
    pr({ number: 343, labels: [{ name: "documentation" }], head: { ref: "feature/#340-x", repo: { full_name: "someone/r" } } }),
  ];
  const fields = planRefresh(
    issue({ labels: [{ name: "refactor" }, { name: WORKING_LABEL }], assignees: [{ login: "LuvZian" }, { login: "D-Gyun103" }] }),
    prs,
    REPO,
    row(STATUS.DOING, ["기획"]),
  );

  assert.deepEqual(fields, { assignees: ["LuvZian", "D-Gyun103"], labels: ["refactor"], parts: ["기획", "백엔드", "프론트"] });
  // 행이 없는 이슈를 새로 만들 때도 PR 라벨로 파트를 채운다
  assert.deepEqual(planBackfill(issue({ labels: [] }), prs, REPO).parts, ["백엔드", "프론트"]);
});

const API = `https://api.github.com/repos/${REPO}`;
const summary = (completed, total) => ({ completed, total, percent_completed: total ? Math.round((completed / total) * 100) : 0 });
// REST로 다시 조회한 이슈에는 상위 이슈 URL과 서브 이슈 진행이 늘 들어 있다
const restIssue = (overrides = {}) =>
  issue({ repository_url: API, parent_issue_url: null, sub_issues_summary: summary(0, 0), ...overrides });
const parentIssue = (completed, total, overrides = {}) =>
  restIssue({ number: 200, sub_issues_summary: summary(completed, total), ...overrides });
const subIssue = (overrides = {}) => restIssue({ number: 394, parent_issue_url: `${API}/issues/200`, ...overrides });

test("#393-S1 서브 이슈 행에는 상위 이슈 번호를 넣고, 상위 이슈가 없거나 다른 저장소에 있으면 비우며, 응답에 필드가 없으면 보내지 않는다", () => {
  const plan = (target) => planIssueEvent({ action: "edited", issue: target, row: row(STATUS.TODO) }).fields.parent;

  assert.equal(plan(subIssue()), 200);
  assert.equal(plan(restIssue()), null);
  assert.equal(plan(subIssue({ parent_issue_url: "https://api.github.com/repos/other/repo/issues/200" })), null);
  assert.equal(plan(issue()), undefined);
});

test("#393-S2 상위 이슈 행의 진행에 닫힌 서브 이슈 수/전체를 적고, 서브 이슈가 없으면 비운다", () => {
  const ownEvent = planIssueEvent({ action: "labeled", issue: parentIssue(1, 2), row: row(STATUS.DOING) });
  assert.equal(ownEvent.fields.progress, "1/2");

  const fromSubIssue = planParent({ parentIssue: parentIssue(2, 2), parentRow: row(STATUS.DOING), childStatus: STATUS.DONE });
  assert.equal(fromSubIssue.progress, "2/2");

  const detached = planIssueEvent({ action: "edited", issue: parentIssue(0, 0), row: row(STATUS.TODO) });
  assert.equal(detached.fields.progress, "");
});

test("#393-S3 서브 이슈가 산책 중 이상이거나 닫힌 서브 이슈가 있으면 상위 행을 산책 중으로 앞으로만 옮기고, 상위 이슈가 닫혔거나 행이 없으면 상태를 건드리지 않는다", () => {
  const status = (parent, parentStatus, childStatus) =>
    planParent({ parentIssue: parent, parentRow: row(parentStatus), childStatus }).status;

  assert.equal(status(parentIssue(0, 2), STATUS.TODO, STATUS.DOING), STATUS.DOING);
  assert.equal(status(parentIssue(0, 2), STATUS.TODO, STATUS.REVIEW), STATUS.DOING);
  assert.equal(status(parentIssue(1, 2), STATUS.TODO, null), STATUS.DOING);
  // 서브 이슈가 대기면 옮기지 않고, 이미 앞선 상태는 되돌리지 않는다
  assert.equal(status(parentIssue(0, 2), STATUS.TODO, STATUS.TODO), undefined);
  assert.equal(status(parentIssue(1, 2), STATUS.REVIEW, STATUS.DONE), null);
  assert.equal(status(parentIssue(2, 2, { state: "closed", state_reason: "completed" }), STATUS.DONE, STATUS.DONE), undefined);
  assert.equal(planParent({ parentIssue: parentIssue(1, 2), parentRow: null, childStatus: STATUS.DONE }), null);

  // 상위 이슈 행을 새로 만들 때도 닫힌 서브 이슈가 있으면 산책 중이다
  const created = planIssueEvent({ action: "edited", issue: parentIssue(1, 2), row: null });
  assert.equal(created.fields.status, STATUS.DOING);
});

test("#393-S4 행이 없는 이슈를 완료로 닫으면 머지한 팀 PR 링크와 브랜치를 넣고, 이미 있는 행의 PR 링크는 그대로 둔다", () => {
  const merged = pr({ state: "closed", merged_at: "2026-11-30T16:00:00Z" });
  const closed = (target) =>
    planIssueEvent({ action: "closed", issue: closedIssue("completed"), row: target, mergedPr: merged });

  assert.equal(closed(null).op, "create");
  assert.equal(closed(null).fields.prUrl, merged.html_url);
  assert.equal(closed(null).fields.branch, "feature/#340-notion-todo-sync");
  assert.equal(closed(row(STATUS.REVIEW)).fields.prUrl, undefined);
});

test("#393-S5 수동 실행은 상위 이슈·진행을 GitHub 값에 맞추고, 서브 이슈가 시작된 열린 상위 이슈만 산책 중으로 앞으로 옮긴다", () => {
  const working = subIssue({ labels: [{ name: WORKING_LABEL }] });
  const waiting = subIssue({ number: 395, parent_issue_url: `${API}/issues/201` });
  const started = startedParents([working, waiting, parentIssue(0, 1)], [], REPO);
  assert.deepEqual([...started], [200]);

  const refreshed = planRefresh(parentIssue(0, 1), [], REPO, row(STATUS.TODO), { subIssueStarted: true });
  assert.equal(refreshed.parent, null);
  assert.equal(refreshed.progress, "0/1");
  assert.equal(refreshed.status, STATUS.DOING);
  assert.equal(planRefresh(working, [], REPO, row(STATUS.DOING)).parent, 200);
  assert.equal(planRefresh(parentIssue(0, 1), [], REPO, row(STATUS.TODO)).status, undefined);

  const created = planBackfill(parentIssue(0, 1), [], REPO, { subIssueStarted: true });
  assert.equal(created.status, STATUS.DOING);
});
