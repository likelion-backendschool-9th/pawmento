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
// 이때만 meta.yml과 같은 규칙(연 사람을 담당자로, Docs: 제목에 documentation)을 미리 적용한다
const META_ACTIONS = new Set(["opened", "reopened", "edited"]);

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
// 동시에 돌면 두 실행이 모두 행이 없다고 보고 각자 만들거나, 서로가 쓴 상태를 덮어쓴다.
// PR은 payload의 브랜치·제목으로 묶기만 하고, 반영할 값은 sync.mjs가 다시 조회해서 정한다
export function concurrencyGroup(eventName, event) {
  if (eventName === "issues") return `issue-${event.issue.number}`;
  if (eventName === "pull_request_target") {
    const pr = event.pull_request;
    const number = issueNumberOfPr({ headRef: pr.head?.ref, title: pr.title });
    return number ? `issue-${number}` : `pr-${pr.number}`;
  }
  return eventName;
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
// 수동 채우기·이슈 이벤트·PR 이벤트가 같은 이슈에 같은 상태를 내도록 이 함수 하나로 정한다
export function initialStatus(issue, { hasOpenPr, hasClosedPr = false }) {
  if (issue.state === "closed") return issue.state_reason === "completed" ? STATUS.DONE : null;
  if (hasOpenPr) return STATUS.REVIEW;
  if (hasClosedPr || labelNames(issue).includes(WORKING_LABEL)) return STATUS.DOING;
  return STATUS.TODO;
}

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

function partLabelsOf(issue, withMetaDefaults) {
  const names = labelNames(issue);
  return withMetaDefaults && /^Docs:/.test(issue.title) ? [...names, "documentation"] : names;
}

// 이슈에서 다시 맞추는 값. 파트는 라벨로 더할 것이 있을 때만 보낸다.
// 보낼 때는 배열 전체를 쓰므로, 더할 것이 없는데도 보내면 방금 사람이 고른 파트를 지울 수 있다
function issueFields(issue, row, { withMetaDefaults = false } = {}) {
  const fields = {
    title: taskTitle(issue.title),
    number: issue.number,
    assignees: assigneesOf(issue, withMetaDefaults),
  };
  const parts = partsFor(partLabelsOf(issue, withMetaDefaults), row?.parts ?? []);
  if (!row || parts.length > row.parts.length) fields.parts = parts;
  return fields;
}

function prFields(pr) {
  return { prUrl: pr.html_url, branch: pr.head.ref };
}

// openPr: 이 이슈에 연결된 리뷰 PR(latestReviewPr) 또는 null
// hasClosedPr: 이 이슈에 연결된 닫힌 팀 PR이 있는지(hasClosedTeamPr). 행을 만들 때와 다시 열 때만 쓴다
// rerun: Actions에서 지난 실행을 다시 돌린 경우. meta.yml은 이미 돌았고 그 뒤 사람이 담당자를 바꿨을 수 있어
// meta.yml 규칙을 미리 적용하지 않는다
// 반환값: { op: "create" | "update" | "trash" | "none", fields, removeWorkingLabel }
// fields.status가 없으면 상태는 그대로 둔다
export function planIssueEvent({ action, issue, row, openPr = null, hasClosedPr = false, rerun = false }) {
  if (action === "closed" && issue.state !== "closed") return { op: "none" };
  if (action === "reopened" && issue.state !== "open") return { op: "none" };

  const fields = issueFields(issue, row, { withMetaDefaults: !rerun && META_ACTIONS.has(action) });

  // 같은 이슈의 실행은 차례로 돌고, 차례를 기다리던 실행은 다음 실행이 오면 취소된다(#377).
  // 완료로 닫힌 이슈인데 행이 아직 완료가 아니면 닫힘 이벤트가 취소된 것이라, 이 이벤트가 대신 완료로 옮긴다
  const missedClose = issue.state === "closed" && issue.state_reason === "completed" && row && row.status !== STATUS.DONE;
  if (action === "closed" || missedClose) {
    // 완료가 아닌 사유(not planned, duplicate)는 한 일이 아니므로 행을 지운다.
    // 작업 중 라벨은 남겨 두어, 다시 열면 산책 중으로 돌아오게 한다
    if (issue.state_reason !== "completed") return { op: row ? "trash" : "none" };
    fields.status = nextStatus(row?.status, STATUS.DONE);
    fields.date = seoulDate(issue.closed_at);
    return { op: row ? "update" : "create", fields, removeWorkingLabel: true };
  }

  if (issue.state === "closed") {
    // 닫힌 이슈의 제목·라벨을 고친 경우. 상태는 건드리지 않는다
    return row ? { op: "update", fields } : { op: "none" };
  }

  // PR 링크는 행을 새로 만들 때, 다시 열 때, 리뷰 중으로 옮길 때만 넣는다. 그 밖의 이슈 이벤트는 PR 이벤트가 적은
  // 링크를 두고, 리뷰 PR이 둘일 때 다른 PR로 바꾸지 않는다
  const current = initialStatus(issue, { hasOpenPr: !!openPr, hasClosedPr });
  if (action === "reopened") {
    if (openPr) Object.assign(fields, prFields(openPr));
    fields.status = nextStatus(row?.status, current, { allowBack: true });
    fields.date = null;
    return { op: row ? "update" : "create", fields };
  }

  if (!row) {
    if (openPr) Object.assign(fields, prFields(openPr));
    fields.status = current;
    return { op: "create", fields };
  }

  // 취소된 이벤트(작업 중 라벨 붙이기, PR 열기)의 전환을 놓치지 않도록, 이벤트 종류가 아니라
  // 지금 GitHub 상태(작업 중 라벨, 리뷰 PR)로 정한 상태까지 앞으로만 옮긴다 (#377)
  const status = nextStatus(row.status, current);
  if (status) fields.status = status;
  if (status === STATUS.REVIEW) Object.assign(fields, prFields(openPr));
  return { op: "update", fields };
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

  if (!row) {
    Object.assign(fields, issueFields(issue, null));
    fields.status = target ?? initialStatus(issue, { hasOpenPr: false, hasClosedPr });
    return { op: "create", fields };
  }
  // 리뷰 중에서 산책 중으로 가는 것만 뒤로 간다. 대기에서는 앞으로 가는 것이다
  const back = action === "closed" && !otherOpenPr && row.status === STATUS.REVIEW;
  fields.status = nextStatus(row.status, target, { allowBack: back });
  return { op: "update", fields };
}

// 수동 실행으로 기존 이슈를 채울 때 이슈 하나의 행 값. null이면 만들지 않는다.
// 지금 GitHub 값을 그대로 쓴다 (meta.yml은 이미 돌았다)
export function planBackfill(issue, prs, repo) {
  const own = prs
    .filter((pr) => isTeamPr(pr, repo) && issueNumberOfPr({ headRef: pr.head.ref, title: pr.title }) === issue.number)
    .sort((a, b) => a.number - b.number);
  const openPr = latestReviewPr(own, issue.number, repo);
  const status = initialStatus(issue, { hasOpenPr: !!openPr, hasClosedPr: hasClosedTeamPr(own, issue.number, repo) });
  if (!status) return null;

  const fields = { ...issueFields(issue, null), status };
  if (issue.state === "closed") fields.date = seoulDate(issue.closed_at);
  // 리뷰 PR을 먼저, 없으면 머지한 PR 중 가장 최근 것. 머지 없이 닫힌 PR은 쓰지 않는다
  const latest = openPr ?? own.filter((pr) => pr.merged_at).at(-1);
  if (latest) Object.assign(fields, prFields(latest));
  return fields;
}
