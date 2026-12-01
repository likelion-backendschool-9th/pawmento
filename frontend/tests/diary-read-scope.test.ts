import test from "node:test";
import assert from "node:assert/strict";
import { classifyDiaryReadFailure } from "../features/diary/api/diaryReadApi.ts";
import { ApiError } from "../lib/http/apiClient.ts";
import { createDiaryReadScope, type DiaryReadContext } from "../features/diary/hooks/diaryReadScope.ts";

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
  scope.confirmSession(context);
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
  scope.confirmPetAccess(context);
  const fresh = scope.begin("list")!;
  assert(scope.isCurrent(fresh));
  assert.equal(scope.isCurrent(list), false);
  assert.equal(scope.reject(calendar, classifyDiaryReadFailure(forbidden, true)), false, "복구 전 오류도 새 세대를 차단하지 않음");
  assert(scope.isCurrent(fresh));
  unsubscribe();
  for (const deniedAfterReturn of [false, true]) {
    const s = createDiaryReadScope(context);
    const a = s.begin("list")!;
    const delayed = deferred<string>();
    let shown = "";
    s.subscribe(() => { shown = ""; });
    s.setContext({ ...context, petId: "8" });
    const b = s.begin("list")!;
    shown = "접근 가능한 B의 내용";
    if (!deniedAfterReturn) {
      s.reject(a, "pet-access-lost");
      assert(s.isCurrent(b), "A의 403은 접근 가능한 B에 영향 없음");
      assert.equal(shown, "접근 가능한 B의 내용");
      assert(s.begin("calendar"));
    }
    s.setContext(context);
    if (deniedAfterReturn) {
      const returned = s.begin("list")!;
      const response = delayed.promise.then(value => { if (s.isCurrent(returned)) shown = value; });
      s.reject(a, "pet-access-lost");
      delayed.resolve("A로 돌아온 뒤 시작한 늦은 200"); await response;
      assert.equal(shown, "");
    }
    assert.equal(s.begin("list"), null, "A→B→A 전환은 A 차단을 지우지 않음");
    s.setContext({ ...context, accountId: "2" });
    assert(s.begin("list"), "같은 아이 ID도 다른 계정의 접근 차단과 구분");
    s.setContext(context);
    assert.equal(s.begin("list"), null);
    s.confirmPetAccess(context);
    assert(s.begin("list"), "명시적 A 접근 재확인 뒤에만 복구");
  }
});

test("#366-S4 요청 취소·아이/계정 전환·세션/접근 복구·연속 401 알림을 독립 상태에서 확인한다", () => {
  const otherAccount = { ...context, accountId: "2", petId: "9" };

  // 채널별 최신 응답과 개별 실패/취소는 아이 전체 접근 차단과 구분한다.
  {
    const scope = createDiaryReadScope(context);
    const oldMonth = scope.begin("calendar")!;
    const newMonth = scope.begin("calendar")!;
    assert.equal(scope.isCurrent(oldMonth), false, "월 전환: 이전 월 응답 폐기");
    assert(scope.isCurrent(newMonth), "월 전환: 새 월 응답 허용");
    const detail = scope.begin("detail")!;
    assert(scope.reject(detail, classifyDiaryReadFailure(new ApiError(404, "NOT_FOUND", "없는 일기"))), "개별 일기 404는 해당 요청 오류로 처리");
    assert(scope.reject(detail, classifyDiaryReadFailure(forbidden)), "개별 첨부 403으로 아이 전체 거절을 추정하지 않음");
    assert(scope.begin("calendar"), "개별 실패 뒤 다른 조회 허용");
    scope.cancel("detail");
    assert.equal(scope.isCurrent(detail), false, "취소된 상세 응답 폐기");
  }

  // 이전 아이의 403은 현재 아이에 영향이 없지만 같은 세션의 401은 모두 차단한다.
  {
    const scope = createDiaryReadScope(context);
    const oldPet = scope.begin("list")!;
    scope.setContext({ ...context, petId: "8" });
    const pet8 = scope.begin("list")!;
    assert.equal(scope.isCurrent(oldPet), false, "아이 전환: 이전 아이 응답 폐기");
    assert.equal(scope.reject(oldPet, classifyDiaryReadFailure(forbidden, true)), false, "이전 아이의 403 처리");
    assert(scope.isCurrent(pet8), "이전 아이의 403이 현재 아이를 차단하지 않음");
    scope.reject(oldPet, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "세션 만료")));
    assert.equal(scope.isCurrent(pet8), false, "이전 아이 요청의 401도 같은 세션 전체 무효화");
    scope.setContext({ ...context, petId: "9" });
    assert.equal(scope.begin("list"), null, "아이 전환으로 세션 상실을 우회하지 않음");
  }

  // 계정이나 scope 자체가 다른 요청은 현재 세션을 차단할 수 없다.
  {
    const scope = createDiaryReadScope(context);
    const oldAccount = scope.begin("list")!;
    scope.confirmSession(otherAccount);
    const current = scope.begin("list")!;
    scope.reject(oldAccount, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "이전 계정")));
    assert(scope.isCurrent(current), "이전 계정의 401이 새 계정을 차단하지 않음");
    const otherScope = createDiaryReadScope({ ...context, accountId: "3", petId: "9" });
    const unrelated = otherScope.begin("list")!;
    assert.equal(scope.isCurrent(unrelated), false, "다른 scope의 ticket을 게시하지 않음");
    scope.reject(unrelated, classifyDiaryReadFailure(new ApiError(401, "UNAUTHORIZED", "다른 범위")));
    assert(scope.isCurrent(current), "다른 scope의 401이 현재 요청을 차단하지 않음");
  }

  // 아이 재확인은 세션 세대를 바꾸거나 401 차단을 해제하지 않는다.
  {
    const scope = createDiaryReadScope(otherAccount);
    const beforePetCheck = scope.begin("calendar")!;
    scope.confirmPetAccess(otherAccount);
    const afterPetCheck = scope.begin("list")!;
    scope.reject(beforePetCheck, "session-lost");
    assert.equal(scope.isCurrent(afterPetCheck), false, "아이 재확인 전의 401도 같은 세션 차단");
    scope.confirmPetAccess(otherAccount);
    assert.equal(scope.begin("list"), null, "아이 재확인으로 401 차단을 해제하지 않음");
    scope.confirmSession(otherAccount);
    const restored = scope.begin("list")!;
    scope.reject(beforePetCheck, "session-lost");
    assert(scope.isCurrent(restored), "세션 복구 후 이전 세션의 401 무시");
  }

  // 세션 복구는 아이별 403 차단을 해제하지 않는다.
  {
    const scope = createDiaryReadScope(otherAccount);
    const denied = scope.begin("calendar")!;
    scope.reject(denied, "pet-access-lost");
    scope.confirmSession(otherAccount);
    assert.equal(scope.begin("list"), null, "세션 복구로 아이의 403 차단을 해제하지 않음");
    scope.confirmPetAccess(otherAccount);
    const active = scope.begin("list")!;
    assert(scope.isCurrent(active), "아이 접근 재확인 뒤 해당 아이의 새 조회 허용");
  }

  // 연속 401과 복구 후의 중복 알림은 앞 복구 단계의 상태를 물려받지 않는다.
  {
    const scope = createDiaryReadScope(otherAccount);
    const list = scope.begin("list")!;
    const calendar = scope.begin("calendar")!;
    let sessionLost = 0;
    const unsubscribe = scope.subscribe(reason => { if (reason === "session-lost") sessionLost++; });
    scope.reject(list, "session-lost");
    assert.equal(scope.isCurrent(calendar), false, "첫 401에서 진행 중인 달력 조회 무효화");
    assert.equal(scope.begin("list"), null, "첫 401 뒤 새 조회 차단");
    scope.reject(calendar, "session-lost");
    assert.equal(sessionLost, 1, "같은 세션의 연속 401은 로그인 재진입 알림 1회");
    scope.confirmPetAccess(otherAccount);
    assert.equal(scope.begin("list"), null, "아이 재확인만으로 연속 401 차단을 해제하지 않음");
    scope.confirmSession(otherAccount);
    const recovered = scope.begin("list")!;
    scope.reject(list, "session-lost");
    scope.reject(calendar, "session-lost");
    assert(scope.isCurrent(recovered), "복구 후 이전 401은 새 요청을 차단하지 않음");
    assert.equal(sessionLost, 1, "복구 후 이전 401도 로그인 재진입 알림을 반복하지 않음");
    unsubscribe();
  }
});
