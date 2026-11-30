import test from "node:test";
import assert from "node:assert/strict";
import { classifyDiaryReadFailure } from "../features/diary/api/diaryReadApi.ts";
import { ApiError } from "../lib/http/apiClient.ts";
import { createDiaryReadScope, type DiaryReadContext } from "../features/diary/utils/diaryReadScope.ts";

const context: DiaryReadContext = { source: "http", sessionReady: true, accountId: "1", petReady: true, petId: "7" };
const forbidden = new ApiError(403, "FORBIDDEN", "접근 불가");
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>(r => { resolve = r; });
  return { promise, resolve };
}

test("#366-S1 준비된 HTTP 세션·서버 아이만 조회를 시작하며 데모/미선택은 요청을 만들지 않는다", () => {
  const scope = createDiaryReadScope(context);
  assert(scope.begin("list"));
  for (const next of [{ ...context, sessionReady: false }, { ...context, source: "demo" as const }, { ...context, source: null }, { ...context, accountId: null }, { ...context, petId: null }, { ...context, petReady: false }]) {
    scope.setContext(next);
    assert.equal(scope.begin("list"), null, JSON.stringify(next));
  }
  scope.confirmContext(context);
  assert(scope.begin("detail"));
});

test("#366-S4 같은 아이의 권한 403 이후 늦은 목록 200은 내용을 복원하지 않고 재확인 뒤 새 요청만 게시한다", async () => {
  const scope = createDiaryReadScope(context);
  let content = "기존 일기와 첨부";
  const resets: string[] = [];
  const unsubscribe = scope.subscribe(reason => { content = ""; resets.push(reason); });
  const list = scope.begin("list")!;
  const late = deferred<string>();
  const pending = late.promise.then(value => { if (scope.isCurrent(list)) content = value; });
  const calendar = scope.begin("calendar")!;
  assert.equal(scope.reject(calendar, classifyDiaryReadFailure(forbidden, true)), false);
  assert.equal(content, "");
  assert.equal(scope.begin("detail"), null);
  late.resolve("늦게 도착한 비공개 본문"); await pending;
  assert.equal(content, "");
  assert.deepEqual(resets, ["pet-access-lost"]);
  scope.setContext(context);
  assert.equal(scope.begin("list"), null, "같은 선택 상태/자동 재시도로 차단을 풀지 않음");
  scope.confirmContext(context);
  const fresh = scope.begin("list")!;
  assert(scope.isCurrent(fresh));
  assert.equal(scope.isCurrent(list), false);
  assert.equal(scope.reject(calendar, classifyDiaryReadFailure(forbidden, true)), false, "복구 전 오류도 새 세대를 차단하지 않음");
  assert(scope.isCurrent(fresh));
  unsubscribe();
});

test("#366-S4 계정·아이·월 전환/취소의 응답과 세션 상실을 구분하고 개별 실패로 전체 차단하지 않는다", () => {
  const scope = createDiaryReadScope(context);
  const oldMonth = scope.begin("calendar")!;
  const newMonth = scope.begin("calendar")!;
  assert.equal(scope.isCurrent(oldMonth), false);
  assert(scope.isCurrent(newMonth));
  const oldPet = scope.begin("list")!;
  scope.setContext({ ...context, petId: "8" });
  assert.equal(scope.isCurrent(oldPet), false);
  const pet8 = scope.begin("list")!;
  assert.equal(scope.reject(oldPet, classifyDiaryReadFailure(forbidden, true)), false);
  assert(scope.isCurrent(pet8));
  const detail = scope.begin("detail")!;
  assert(scope.reject(detail, classifyDiaryReadFailure(new ApiError(404, "NOT_FOUND", "없는 일기"))));
  assert(scope.reject(detail, classifyDiaryReadFailure(forbidden)), "개별 첨부 실패는 아이 전체 거절로 추정하지 않음");
  assert(scope.begin("calendar"));
  scope.cancel("detail");
  assert.equal(scope.isCurrent(detail), false);
  scope.reject(oldPet, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "세션 만료")));
  assert.equal(scope.isCurrent(pet8), false, "같은 세션의 이전 아이 요청에서 온 401도 세션 전체 무효화");
  scope.setContext({ ...context, petId: "9" });
  assert.equal(scope.begin("list"), null, "아이 전환으로 세션 상실을 우회하지 않음");
  scope.confirmContext({ ...context, accountId: "2", petId: "9" });
  const newAccount = scope.begin("list")!;
  scope.reject(oldPet, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "이전 세션")));
  assert(scope.isCurrent(newAccount));
  const otherScope = createDiaryReadScope({ ...context, accountId: "3", petId: "9" });
  const unrelated = otherScope.begin("list")!;
  assert.equal(scope.isCurrent(unrelated), false);
  scope.reject(unrelated, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "다른 범위")));
  assert(scope.isCurrent(newAccount));
});
