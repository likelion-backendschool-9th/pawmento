"""PR이 더한 API·테스트 수와 테스트가 5개를 넘는 시나리오를 알려 준다.

docs/testing.md의 "테스트를 쓰는 기준"을 PR에서 확인하게 돕는 검사다. 경고만 하고 실패시키지 않는다.
사용법: python3 .github/scripts/test-budget.py <기준 커밋> [<비교 커밋>]
"""

import collections
import os
import re
import subprocess
import sys

BACKEND_TESTS = "backend/src/test"
BACKEND_MAIN = "backend/src/main"
FRONTEND_TESTS = "frontend/tests"

BACKEND_TEST = re.compile(r"^\s*@(Test|ParameterizedTest)\b", re.M)
FRONTEND_TEST = re.compile(r"^\s*test\(", re.M)
API = re.compile(r"@(Get|Post|Put|Patch|Delete)Mapping\b")
# 테스트 이름이 시나리오 번호로 시작한다: @DisplayName("#42-S1 …"), test("#42-S1 …").
# 여러 시나리오는 #31-S22/S25(같은 이슈)나 #31-S22/#14-S8(다른 이슈)처럼 /로 잇고,
# 묶음끼리는 #32-S2/S31 #31-S12/S31 #33-S20처럼 공백으로 잇는다
GROUP = r"#\d+-S\d+(?:/(?:#\d+-)?S\d+)*"
SCENARIO = re.compile(r"""(?:@DisplayName\(|^\s*test\()\s*["'`](""" + GROUP + r"(?: +" + GROUP + ")*)", re.M)
PART = re.compile(r"(?:#(\d+)-)?S(\d+)")

API_BUDGET = 7
SCENARIO_LIMIT = 5


def files(rev, path, suffixes):
    # -z가 없으면 한글 경로를 따옴표와 8진수로 감싸 확장자 비교를 통과하지 못한다
    out = subprocess.run(["git", "ls-tree", "-r", "-z", "--name-only", rev, "--", path], capture_output=True,
                         text=True, check=True).stdout
    return [name for name in out.split("\0") if name.endswith(suffixes)]


def scenario_ids(text):
    ids = []
    for label in SCENARIO.findall(text):
        issue = None
        for part in re.split(r"[/ ]+", label):
            match = PART.fullmatch(part)
            issue = match.group(1) or issue
            ids.append(f"#{issue}-S{match.group(2)}")
    return ids


def read(rev, name):
    return subprocess.run(["git", "show", f"{rev}:{name}"], capture_output=True, text=True, check=True).stdout


def measure(rev):
    counts = collections.Counter()
    scenarios = collections.Counter()
    for name in files(rev, BACKEND_TESTS, (".java",)):
        text = read(rev, name)
        counts["backend"] += len(BACKEND_TEST.findall(text))
        scenarios.update(scenario_ids(text))
    for name in files(rev, FRONTEND_TESTS, (".ts", ".tsx")):
        text = read(rev, name)
        counts["frontend"] += len(FRONTEND_TEST.findall(text))
        scenarios.update(scenario_ids(text))
    for name in files(rev, BACKEND_MAIN, (".java",)):
        counts["api"] += len(API.findall(read(rev, name)))
    return counts, scenarios


def main():
    base = sys.argv[1]
    head = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
    before, before_scenarios = measure(base)
    after, after_scenarios = measure(head)

    added_api = after["api"] - before["api"]
    added_backend = after["backend"] - before["backend"]
    added_frontend = after["frontend"] - before["frontend"]
    crowded = sorted((sid, before_scenarios[sid], count) for sid, count in after_scenarios.items()
                     if count > SCENARIO_LIMIT and count > before_scenarios[sid])

    warnings = []
    # API를 더하지 않은 PR(버그 수정, 기존 API 규칙 추가)은 API 하나만큼의 예산으로 본다
    budget = max(added_api, 1) * API_BUDGET
    if added_backend > budget:
        warnings.append(f"API {max(added_api, 0)}개를 더하고 백엔드 테스트 {added_backend}개를 더했습니다. 기본 예산은 "
                        f"더한 API 하나당 {API_BUDGET}개이고, API를 더하지 않은 PR은 {API_BUDGET}개까지로 봅니다. "
                        f"넘는 이유를 PR 본문에 적어 주세요.")
    for sid, old, new in crowded:
        warnings.append(f"{sid} 시나리오의 테스트가 {old}개에서 {new}개가 되어 {SCENARIO_LIMIT}개를 넘습니다. "
                        f"이유를 PR 본문에 적어 주세요.")

    summary = [
        "## 테스트 수 (docs/testing.md의 테스트를 쓰는 기준)",
        "",
        "| 구분 | 기준 | 이 PR | 변화 |",
        "| --- | --- | --- | --- |",
        f"| API | {before['api']} | {after['api']} | {added_api:+d} |",
        f"| 백엔드 테스트 | {before['backend']} | {after['backend']} | {added_backend:+d} |",
        f"| 프론트엔드 테스트 | {before['frontend']} | {after['frontend']} | {added_frontend:+d} |",
        "",
    ]
    summary += [f"- {text}" for text in warnings] or ["- 경고 없음"]
    print("\n".join(summary))

    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as out:
            out.write("\n".join(summary) + "\n")
    for text in warnings:
        print(f"::warning title=테스트 예산::{text}")


if __name__ == "__main__":
    main()
