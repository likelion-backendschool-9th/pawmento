// GitHub 이슈·PR 이벤트를 Notion 할 일 DB의 행 값으로 바꾸는 규칙 (#340).
// 외부 호출 없이 입력만 보고 정한다. 호출은 sync.mjs가 한다.
// 이슈·PR은 이벤트 payload가 아니라 실행할 때 다시 조회한 값을 받는다. 이벤트가 늦게 돌거나
// 다시 실행돼도 지금 상태와 맞지 않는 전환은 하지 않기 위해서다.

export const STATUS = Object.freeze({
  TODO: "🥚 대기",
  DOING: "🐕 산책 중",
  REVIEW: "👀 리뷰 중",
  DONE: "🦴 완료",
});

const RANK = {
  [STATUS.TODO]: 0,
  [STATUS.DOING]: 1,
  [STATUS.REVIEW]: 2,
  [STATUS.DONE]: 3,
};

export const WORKING_LABEL = "작업 중";

// 라벨로 채우는 파트. 나머지 파트(기획·디자인·인프라·배포)는 사람이 고른다
const LABEL_PARTS = { backend: "백엔드", frontend: "프론트", documentation: "문서" };

// CONTRIBUTING.md의 커밋 유형. 할 일 제목에는 유형을 붙이지 않는다
const TYPE_PREFIX = /^(Feat|Fix|Docs|Style|Refactor|Test|Chore|Design|!BREAKING CHANGE|!HOTFIX):\s*/;

// meta.yml이 담당자·라벨을 붙이는 이벤트. meta.yml은 GITHUB_TOKEN으로 붙여 이 워크플로를 다시 깨우지 않으므로,
// 이때만 meta.yml과 같은 규칙(연 사람을 담당자로, 제목 유형에 맞는 라벨)을 미리 적용한다
const META_ACTIONS = new Set(["opened", "reopened", "edited"]);

// meta.yml의 제목 유형 → 라벨 표와 같다
const TYPE_LABELS = [
  [/^(Feat|Design):/, "enhancement"],
  [/^(Fix|!HOTFIX):/, "bug"],
  [/^Docs:/, "documentation"],
  [/^Test:/, "test"],
  [/^Refactor:/, "refactor"],
  [/^(Chore|Style):/, "chore"],
  [/^!BREAKING CHANGE:/, "breaking change"],
];

export function taskTitle(issueTitle) {
  return issueTitle.replace(TYPE_PREFIX, "").trim() || issueTitle;
}

// develop → main 배포, main → develop 역반영 PR. 제목에 (#번호)가 섞여도 한 이슈의 작업이 아니다
const RELEASE_BRANCHES = new Set(["develop", "main"]);

// `유형/#이슈-설명` 형식의 브랜치를 먼저 보고, 아니면 PR 제목의 `(#이슈)`나 `(#이슈, …)`를 본다
export function issueNumberOfPr({ headRef, title }) {
  if (RELEASE_BRANCHES.has(headRef)) return null;
  const match = /^[\w.-]+\/#(\d+)-/.exec(headRef ?? "") ?? /\(#(\d+)[),]/.exec(title ?? "");
  return match ? Number(match[1]) : null;
}

// 같은 이슈의 이벤트를 차례로 돌리는 concurrency 묶음 이름 (#377). 이슈 이벤트와 그 이슈에 연결된 PR 이벤트가 같은 이름을 갖는다.
// 동시에 돌면 두 실행이 모두 행이 없다고 보고 각자 만들거나, 서로가 쓴 상태를 덮어쓴다
export function concurrencyGroup(eventName, event) {
  if (eventName === "issues") return `issue-${event.issue.number}`;
  if (eventName === "pull_request_target") return prGroup(event.pull_request);
  return eventName;
}

// PR이 속하는 묶음. 묶음은 이벤트 payload로 정하고 sync.mjs는 PR을 다시 조회하므로, 기다리는 사이 제목이 바뀌면
// 다른 이슈의 묶음에서 그 이슈를 고치게 된다. 그래서 sync.mjs는 다시 조회한 PR의 묶음이 지금 묶음과 다르면 건너뛴다
export function prGroup(pr) {
  const number = issueNumberOfPr({ headRef: pr.head?.ref, title: pr.title });
  return number ? `issue-${number}` : `pr-${pr.number}`;
}

// 공개 저장소라 포크에서 온 PR은 반영하지 않는다. 팀원은 저장소에 직접 브랜치를 올린다
export function isTeamPr(pr, repo) {
  return pr.head?.repo?.full_name === repo;
}

// 이 이슈에 연결된 팀 PR 중 리뷰를 요청한(열려 있고 draft가 아닌) 가장 최근 PR
export function latestReviewPr(prs, number, repo, { except } = {}) {
  return (
    prs
      .filter(
        (pr) =>
          pr.number !== except &&
          pr.state === "open" &&
          !pr.draft &&
          isTeamPr(pr, repo) &&
          issueNumberOfPr({ headRef: pr.head.ref, title: pr.title }) === number,
      )
      .sort((a, b) => a.number - b.number)
      .at(-1) ?? null
  );
}

// 이 이슈에 연결된 팀 PR 중 닫힌(머지 포함) PR이 있는지. 이슈가 열려 있으면 PR을 올렸다 닫은 뒤
// 작업이 이어지는 상태다. 행을 처음 만들 때 PR 이벤트(S5)와 같은 산책 중으로 맞추는 데 쓴다
export function hasClosedTeamPr(prs, number, repo) {
  return prs.some(
    (pr) =>
      pr.state === "closed" &&
      isTeamPr(pr, repo) &&
      issueNumberOfPr({ headRef: pr.head.ref, title: pr.title }) === number,
  );
}

// 라벨에 맞는 파트를 더하기만 한다. 사람이 고른 파트는 지우지 않는다
export function partsFor(labelNames, existing = []) {
  const parts = [...existing];
  for (const name of labelNames) {
    // constructor 같은 라벨이 객체에서 물려받은 값을 꺼내지 않게 직접 정의한 키만 본다
    const part = Object.hasOwn(LABEL_PARTS, name) ? LABEL_PARTS[name] : null;
    if (part && !parts.includes(part)) parts.push(part);
  }
  return parts;
}

// 팀이 한국에 있으므로 닫은 날은 한국 날짜로 적는다
export function seoulDate(iso) {
  return new Date(iso).toLocaleDateString("sv-SE", { timeZone: "Asia/Seoul" });
}

// 상태는 앞으로만 옮긴다. Notion에서 직접 앞당긴 상태를 덮어쓰지 않기 위해서다.
// 바꿀 필요가 없으면 null
export function nextStatus(current, target, { allowBack = false } = {}) {
  if (!target || current === target) return null;
  if (!(current in RANK)) return allowBack || current == null ? target : null;
  return allowBack || RANK[target] > RANK[current] ? target : null;
}

// 행이 없을 때(또는 다시 열 때) GitHub 상태만 보고 정하는 상태. null이면 행을 만들지 않는다.
// 수동 채우기·이슈 이벤트·PR 이벤트가 같은 이슈에 같은 상태를 내도록 이 함수 하나로 정한다.
// 상위 이슈는 닫힌 서브 이슈가 있으면 산책 중이다(#393-S3). subIssueStarted는 수동 실행이 서브 이슈 행 상태로 정한다
export function initialStatus(issue, { hasOpenPr, hasClosedPr = false, subIssueStarted = false }) {
  if (issue.state === "closed") return issue.state_reason === "completed" ? STATUS.DONE : null;
  if (hasOpenPr) return STATUS.REVIEW;
  if (hasClosedPr || labelNames(issue).includes(WORKING_LABEL)) return STATUS.DOING;
  if (subIssueStarted || closedSubIssues(issue) > 0) return STATUS.DOING;
  return STATUS.TODO;
}

// 같은 저장소의 상위 이슈 번호(#393-S1). 다른 저장소의 상위 이슈는 행이 없으므로 없는 것(null)으로 본다.
// 응답에 필드가 없으면 undefined(모름)로 두어 관계 열을 보내지 않는다
export function parentNumberOf(issue) {
  if (issue.parent_issue_url === undefined || !issue.repository_url) return undefined;
  const prefix = `${issue.repository_url}/issues/`.toLowerCase();
  const url = issue.parent_issue_url?.toLowerCase();
  return url?.startsWith(prefix) ? Number(url.slice(prefix.length)) || null : null;
}

// 상위 이슈 행의 진행 열(#393-S2). GitHub가 상위 이슈에 보여 주는 닫힌 서브 이슈 수/전체이고, 서브 이슈가 없으면 비운다
export function progressOf(issue) {
  const summary = issue.sub_issues_summary;
  if (!summary) return undefined;
  return summary.total > 0 ? `${summary.completed}/${summary.total}` : "";
}

function closedSubIssues(issue) {
  return issue.sub_issues_summary?.completed ?? 0;
}

const isStarted = (status) => RANK[status] >= RANK[STATUS.DOING];

export function labelNames(issue) {
  return (issue.labels ?? []).map((label) => (typeof label === "string" ? label : label.name));
}

// meta.yml은 기존 담당자를 그대로 두고 연 사람을 더한다(봇 제외)
function assigneesOf(issue, withMetaDefaults) {
  const logins = (issue.assignees ?? []).map((user) => user.login);
  const author = issue.user?.type === "Bot" ? null : issue.user?.login;
  if (!withMetaDefaults || !author || logins.includes(author)) return logins;
  return [...logins, author];
}

function issueLabelsOf(issue, withMetaDefaults) {
  const names = labelNames(issue);
  const typeLabel = withMetaDefaults ? TYPE_LABELS.find(([pattern]) => pattern.test(issue.title))?.[1] : null;
  return typeLabel && !names.includes(typeLabel) ? [...names, typeLabel] : names;
}

// `라벨` 열에 넣을 이슈 라벨(#363-S1). 작업 중은 상태로 보이므로 뺀다
function labelColumnOf(labels) {
  return labels.filter((name) => name !== WORKING_LABEL);
}

// 라벨로 더할 파트가 있을 때만 parts를 넣는다. 보낼 때는 배열 전체를 쓰므로, 더할 것이 없는데도 보내면
// 방금 사람이 고른 파트를 지울 수 있다
function withParts(fields, labelNames, existing) {
  const parts = partsFor(labelNames, existing ?? []);
  if (!existing || parts.length > existing.length) fields.parts = parts;
  return fields;
}

// 상위 이슈(fields.parent)와 진행 열(#393-S1·S2). 응답에 필드가 없으면 보내지 않는다.
// 상위 이슈 번호는 sync.mjs가 Notion 관계에 쓸 상위 행 id로 바꾼다
function withSubIssues(fields, issue) {
  const parent = parentNumberOf(issue);
  if (parent !== undefined) fields.parent = parent;
  const progress = progressOf(issue);
  if (progress !== undefined) fields.progress = progress;
  return fields;
}

// 이슈에서 다시 맞추는 값
function issueFields(issue, row, { withMetaDefaults = false } = {}) {
  const labels = issueLabelsOf(issue, withMetaDefaults);
  const fields = {
    title: taskTitle(issue.title),
    number: issue.number,
    assignees: assigneesOf(issue, withMetaDefaults),
    labels: labelColumnOf(labels),
  };
  return withParts(withSubIssues(fields, issue), labels, row?.parts);
}

// 이 이슈에 연결된 팀 PR(번호 순)
function teamPrsOf(prs, number, repo) {
  return prs
    .filter((pr) => isTeamPr(pr, repo) && issueNumberOfPr({ headRef: pr.head.ref, title: pr.title }) === number)
    .sort((a, b) => a.number - b.number);
}

function prFields(pr) {
  return { prUrl: pr.html_url, branch: pr.head.ref };
}

// 이 이슈에 연결된 팀 PR 중 가장 최근에 머지한 PR. 머지 없이 닫힌 PR은 쓰지 않는다
export function latestMergedPr(prs, number, repo) {
  return teamPrsOf(prs, number, repo).filter((pr) => pr.merged_at).at(-1) ?? null;
}

// openPr: 이 이슈에 연결된 리뷰 PR(latestReviewPr) 또는 null
// hasClosedPr: 이 이슈에 연결된 닫힌 팀 PR이 있는지(hasClosedTeamPr). 행을 만들 때와 다시 열 때만 쓴다
// mergedPr: 이 이슈에 연결된 가장 최근 머지 PR(latestMergedPr) 또는 null. 행을 만들 때 리뷰 PR이 없으면 이 링크를 넣는다
// rerun: Actions에서 지난 실행을 다시 돌린 경우. meta.yml은 이미 돌았고 그 뒤 사람이 담당자를 바꿨을 수 있어
// meta.yml 규칙을 미리 적용하지 않는다
// 반환값: { op: "create" | "update" | "trash" | "none", fields, removeWorkingLabel }
// fields.status가 없으면 상태는 그대로 둔다
export function planIssueEvent({
  action,
  issue,
  labelName,
  row,
  openPr = null,
  hasClosedPr = false,
  mergedPr = null,
  rerun = false,
}) {
  if (action === "closed" && issue.state !== "closed") return { op: "none" };
  if (action === "reopened" && issue.state !== "open") return { op: "none" };

  const fields = issueFields(issue, row, { withMetaDefaults: !rerun && META_ACTIONS.has(action) });
  // 행을 새로 만들 때 넣는 PR 링크. 수동 실행(planBackfill)과 같이 리뷰 PR을 먼저, 없으면 머지한 PR을 쓴다(#393-S4)
  const createPr = row ? null : (openPr ?? mergedPr);

  if (action === "closed") {
    // 완료가 아닌 사유(not planned, duplicate)는 한 일이 아니므로 행을 지운다.
    // 작업 중 라벨은 남겨 두어, 다시 열면 산책 중으로 돌아오게 한다
    if (issue.state_reason !== "completed") return { op: row ? "trash" : "none" };
    if (createPr) Object.assign(fields, prFields(createPr));
    fields.status = nextStatus(row?.status, STATUS.DONE);
    fields.date = seoulDate(issue.closed_at);
    return { op: row ? "update" : "create", fields, removeWorkingLabel: true };
  }

  if (issue.state === "closed") {
    // 닫힌 이슈의 제목·라벨을 고친 경우. 상태는 건드리지 않는다
    return row ? { op: "update", fields } : { op: "none" };
  }

  // PR 링크는 행을 새로 만들 때와 다시 열 때만 넣는다. 그 밖의 이슈 이벤트는 PR 이벤트가 적은 링크를 두고,
  // 리뷰 PR이 둘일 때 다른 PR로 바꾸지 않는다
  const current = initialStatus(issue, { hasOpenPr: !!openPr, hasClosedPr });
  if (action === "reopened") {
    if (openPr ?? createPr) Object.assign(fields, prFields(openPr ?? createPr));
    fields.status = nextStatus(row?.status, current, { allowBack: true });
    fields.date = null;
    return { op: row ? "update" : "create", fields };
  }

  if (!row) {
    if (createPr) Object.assign(fields, prFields(createPr));
    fields.status = current;
    return { op: "create", fields };
  }

  if (action === "labeled" && labelName === WORKING_LABEL && labelNames(issue).includes(WORKING_LABEL)) {
    fields.status = nextStatus(row.status, STATUS.DOING);
  }
  return { op: "update", fields };
}

// 서브 이슈의 이벤트에서 상위 이슈 행에 보낼 값(#393-S2·S3). null이면 상위 행이 없어 보내지 않는다.
// 서브 이슈를 붙이거나 떼는 것은 워크플로를 깨우지 않아서, 서브 이슈 자신의 이벤트가 상위 행의 진행을 다시 적는다.
// 상태는 앞으로만, 산책 중까지만 옮긴다. 완료는 상위 이슈를 닫을 때 상위 이슈의 이벤트가 정하고,
// 상위 이슈가 닫혀 있으면 상태는 건드리지 않는다
// childStatus: 이번 이벤트를 반영한 뒤의 서브 이슈 행 상태. 행이 없으면 null
export function planParent({ parentIssue, parentRow, childStatus }) {
  if (!parentRow) return null;
  const fields = {};
  const progress = progressOf(parentIssue);
  if (progress !== undefined) fields.progress = progress;
  if (parentIssue.state === "open" && (isStarted(childStatus) || closedSubIssues(parentIssue) > 0)) {
    fields.status = nextStatus(parentRow.status, STATUS.DOING);
  }
  return fields;
}

// otherOpenPr: 같은 이슈의 다른 리뷰 PR(latestReviewPr에서 이 PR을 뺀 것) 또는 null
// hasClosedPr: 이 이슈에 연결된 닫힌 팀 PR이 있는지. 행이 없을 때 draft PR 이벤트로 만드는 경우에만 쓴다
export function planPrEvent({ action, pr, issue, row, otherOpenPr = null, hasClosedPr = false }) {
  if (issue.state === "closed") return { op: "none" };
  // 늦게 돈 열림 이벤트가 이미 닫힌 PR을, 늦게 돈 닫힘 이벤트가 다시 열린 PR을 반영하지 않는다
  if ((action === "closed") !== (pr.state === "closed")) return { op: "none" };

  let fields;
  let target;
  if (action === "closed") {
    if (otherOpenPr) {
      // 다른 리뷰 PR이 남아 있으면 리뷰 중을 유지하고, 링크를 열린 PR로 바꾼다
      fields = prFields(otherOpenPr);
      target = STATUS.REVIEW;
    } else {
      // 머지했어도 이슈가 열려 있으면 작업이 이어진다. 서브 이슈로 나누지 않고 PR을 여러 번 올린 경우다
      fields = {};
      target = STATUS.DOING;
    }
  } else if (pr.draft) {
    // draft는 리뷰 PR이 아니다. 다른 리뷰 PR이 있으면 그 PR을 적고, 없을 때만 draft를 적는다
    fields = prFields(otherOpenPr ?? pr);
    target = otherOpenPr ? STATUS.REVIEW : null;
  } else {
    fields = prFields(pr);
    target = STATUS.REVIEW;
  }

  // backend·frontend 라벨은 labeler.yml이 이슈가 아니라 PR에 붙인다. PR 라벨로 파트를 더한다(#363-S2).
  // labeler.yml보다 먼저 돈 열림 이벤트에는 라벨이 아직 없을 수 있고, 같은 PR의 다음 이벤트에서 채워진다
  if (!row) {
    const issuePart = issueFields(issue, null);
    Object.assign(fields, issuePart);
    fields.parts = partsFor(labelNames(pr), issuePart.parts);
    fields.status = target ?? initialStatus(issue, { hasOpenPr: false, hasClosedPr });
    return { op: "create", fields };
  }
  withParts(fields, labelNames(pr), row.parts);
  // 리뷰 중에서 산책 중으로 가는 것만 뒤로 간다. 대기에서는 앞으로 가는 것이다
  const back = action === "closed" && !otherOpenPr && row.status === STATUS.REVIEW;
  fields.status = nextStatus(row.status, target, { allowBack: back });
  return { op: "update", fields };
}

// 연결된 팀 PR들의 라벨. 수동 실행이 PR 라벨로 파트를 채울 때 쓴다
function prLabelsOf(own) {
  return own.flatMap((pr) => labelNames(pr));
}

// 수동 실행에서 GitHub 값만 보고 정하는 이슈의 상태
function backfillStatus(issue, own, repo, subIssueStarted = false) {
  const openPr = latestReviewPr(own, issue.number, repo);
  const hasClosedPr = hasClosedTeamPr(own, issue.number, repo);
  return initialStatus(issue, { hasOpenPr: !!openPr, hasClosedPr, subIssueStarted });
}

// 수동 실행에서 서브 이슈 중 하나라도 산책 중 이상인 상위 이슈 번호들(#393-S5)
export function startedParents(issues, prs, repo) {
  const started = new Set();
  for (const issue of issues) {
    const parent = parentNumberOf(issue);
    if (parent && isStarted(backfillStatus(issue, teamPrsOf(prs, issue.number, repo), repo))) started.add(parent);
  }
  return started;
}

// 수동 실행으로 기존 이슈를 채울 때 이슈 하나의 행 값. null이면 만들지 않는다.
// 지금 GitHub 값을 그대로 쓴다 (meta.yml은 이미 돌았다)
// subIssueStarted: 이 이슈의 서브 이슈 중 하나라도 산책 중 이상인지(startedParents)
export function planBackfill(issue, prs, repo, { subIssueStarted = false } = {}) {
  const own = teamPrsOf(prs, issue.number, repo);
  const status = backfillStatus(issue, own, repo, subIssueStarted);
  if (!status) return null;

  const fields = { ...issueFields(issue, null), status };
  fields.parts = partsFor(prLabelsOf(own), fields.parts);
  if (issue.state === "closed") fields.date = seoulDate(issue.closed_at);
  const latest = latestReviewPr(own, issue.number, repo) ?? latestMergedPr(own, issue.number, repo);
  if (latest) Object.assign(fields, prFields(latest));
  return fields;
}

// 수동 실행에서 이미 있는 행을 GitHub 값에 맞출 때의 값(#363-S3). 라벨·담당·상위 이슈·진행은 GitHub 값 그대로,
// 파트는 이슈와 연결된 PR의 라벨로 더하기만 한다. 마감일·PR 링크와 상태는 이벤트가 맞추므로 건드리지 않는다.
// 상태는 서브 이슈가 시작된 열린 상위 이슈만 산책 중으로 앞으로 옮긴다(#393-S5). 이 기능을 넣기 전에 진행된 서브 이슈를
// 이벤트가 다시 오기 전에 반영하기 위해서다
export function planRefresh(issue, prs, repo, row, { subIssueStarted = false } = {}) {
  const labels = labelNames(issue);
  const fields = withSubIssues({ assignees: assigneesOf(issue, false), labels: labelColumnOf(labels) }, issue);
  if (issue.state === "open" && (subIssueStarted || closedSubIssues(issue) > 0)) {
    const status = nextStatus(row.status, STATUS.DOING);
    if (status) fields.status = status;
  }
  return withParts(fields, [...labels, ...prLabelsOf(teamPrsOf(prs, issue.number, repo))], row.parts);
}
