import assert from "node:assert/strict";
import test from "node:test";
import { createInquiryApi } from "../features/inquiry/api/inquiryApi.ts";
import {
  CLOSED_INQUIRY_NOTICE,
  formatInquiryTime,
  INQUIRY_CATEGORIES,
  memberInquiryCategories,
  INQUIRY_STATUS_LABELS,
  inquiryCategoryLabel,
  inquiryDraftProblem,
  inquiryFailure,
  inquiryLength,
  LOCATION_WITHDRAWAL_OPEN,
  LOCATION_WITHDRAWAL_QUERY,
  LOCATION_WITHDRAWAL_TITLE,
  titleForCategory,
} from "../features/inquiry/utils/inquiryForm.ts";
import {
  EMPTY_INQUIRY_HISTORY,
  InquiryHistoryLoader,
  needsFirstInquiryPage,
  type InquiryHistory,
} from "../features/inquiry/utils/inquiryHistory.ts";
import type { MyInquiry, MyInquiryPage } from "../features/inquiry/api/inquiryApi.ts";
import { ApplicationError } from "../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const inquiryDto = (overrides: Record<string, unknown> = {}) => ({
  inquiryId: 31, category: "SERVICE", title: "앱 사용 문의", content: "산책 기록이 안 보여요", status: "WAITING",
  answer: null, answeredAt: null, createdAt: "2026-12-08T05:03:00Z", ...overrides,
});

function inquiryHttp(respond: (method: string, path: string, body?: unknown) => unknown) {
  const calls: { method: string; path: string; body?: unknown }[] = [];
  const call = async (method: string, path: string, body?: unknown) => {
    calls.push({ method, path, ...(body === undefined ? {} : { body }) });
    const result = respond(method, path, body);
    if (result instanceof Error) throw result;
    return result;
  };
  const http = {
    get: (path: string) => call("GET", path),
    post: (path: string, body?: unknown) => call("POST", path, body),
  } as unknown as ApiClient;
  return { calls, api: createInquiryApi(http) };
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
  } catch (cause) {
    return cause instanceof ApplicationError ? cause.code : "unknown";
  }
  assert.fail("요청이 실패해야 한다");
};

test("#956-S1 유형·제목·내용을 앞뒤 공백을 지워 보내고, 받은 문의를 답변 대기로 읽으며 유형은 위치 철회를 더한 다섯 가지다", async () => {
  assert.deepEqual(INQUIRY_CATEGORIES.map(([value]) => value), ["SERVICE", "BUG", "ACCOUNT", "LOCATION_WITHDRAWAL", "ETC"]);
  const { calls, api } = inquiryHttp(() => inquiryDto());
  const created = await api.submit({ category: "SERVICE", title: " 　앱 사용 문의\t", content: "\n산책 기록이 안 보여요 " });
  assert.deepEqual(calls, [{
    method: "POST", path: "/inquiries",
    body: { category: "SERVICE", title: "앱 사용 문의", content: "산책 기록이 안 보여요" },
  }]);
  assert.deepEqual(created, {
    inquiryId: "31", category: "SERVICE", title: "앱 사용 문의", content: "산책 기록이 안 보여요", status: "WAITING",
    answer: null, answeredAt: null, createdAt: "2026-12-08T05:03:00Z",
  });
  assert.equal(INQUIRY_STATUS_LABELS[created.status], "답변 대기");

  const { calls: listCalls, api: listApi } = inquiryHttp(() => ({
    items: [inquiryDto(), inquiryDto({ inquiryId: 30, title: "예전 문의" })], page: 0, size: 20,
    totalElements: 2, totalPages: 1,
  }));
  const page = await listApi.listMine(0);
  assert.deepEqual(listCalls, [{ method: "GET", path: "/inquiries/me?page=0" }]);
  assert.deepEqual(page.items.map((item) => item.inquiryId), ["31", "30"], "서버가 준 최신순 그대로 보인다");
  assert.equal(page.totalPages, 1);
});

// 내역 화면처럼 상태를 들고, 조회는 테스트가 원하는 순서로 끝낸다.
// React처럼 상태 변경은 commit()에서 화면에 반영되고, effect는 needsFirstPage가 바뀐 커밋에서만 다시 실행된다
function historyScreen() {
  let pending: InquiryHistory = EMPTY_INQUIRY_HISTORY;
  let committed = pending;
  let needs: boolean | null = null;
  const requests: { page: number; signal?: AbortSignal; resolve: (page: MyInquiryPage) => void }[] = [];
  const loader = new InquiryHistoryLoader(
    (page, signal) => new Promise((resolve) => requests.push({ page, signal, resolve })),
    (change) => { pending = change(pending); },
    () => "문의 내역을 불러오지 못했어요.",
  );
  // 렌더를 커밋하고, 화면의 effect처럼 목록이 비었고 읽는 중이 아니면 첫 페이지를 읽는다
  const commit = () => {
    committed = pending;
    const next = needsFirstInquiryPage(committed);
    if (next !== needs) {
      needs = next;
      if (next) void loader.first();
    }
  };
  return { loader, requests, commit, history: () => committed };
}

const mine = (id: number, title: string): MyInquiry => ({
  inquiryId: String(id), category: "SERVICE", title, content: "내용", status: "WAITING",
  answer: null, answeredAt: null, createdAt: "2026-12-08T05:03:00Z",
});
const pageOf = (...items: MyInquiry[]): MyInquiryPage => ({ items, page: 0, totalPages: 1 });
const settle = () => new Promise((resolve) => setImmediate(resolve));

test("#956-S1 보내기 중 내역 탭을 열어 저장 전에 시작한 조회가 저장 성공 뒤 도착해도 버리고, 다시 읽은 목록에서 새 문의가 맨 위에 보인다", async () => {
  for (const order of ["옛 응답이 나중", "옛 응답이 먼저"] as const) {
    const screen = historyScreen();
    screen.commit();
    assert.equal(screen.requests.length, 1, order);
    screen.commit();
    assert.equal(screen.history().loading, true);
    screen.commit();
    assert.equal(screen.requests.length, 1, "읽는 동안은 다시 부르지 않는다");

    // 보내기 성공: 진행 중인 조회를 끊고 첫 페이지를 바로 다시 읽는다
    void screen.loader.restart();
    assert.equal(screen.requests[0].signal?.aborted, true);
    assert.equal(screen.requests.length, 2);
    screen.commit();
    assert.equal(screen.requests.length, 2, "다시 읽는 동안 effect가 또 부르지 않는다");

    const [stale, fresh] = screen.requests;
    const before = pageOf(mine(30, "예전 문의"));
    const after = pageOf(mine(31, "새 문의"), mine(30, "예전 문의"));
    if (order === "옛 응답이 나중") {
      fresh.resolve(after);
      await settle();
      stale.resolve(before);
    } else {
      stale.resolve(before);
      await settle();
      fresh.resolve(after);
    }
    await settle();
    screen.commit();
    assert.deepEqual(screen.history().items.map((item) => item.title), ["새 문의", "예전 문의"], order);
    assert.equal(screen.history().loading, false);
  }
});

test("#956-S1 effect가 첫 페이지를 시작한 렌더가 커밋되기 전에 보내기에 성공해도 첫 페이지를 새로 읽고 멈추지 않는다", async () => {
  const screen = historyScreen();
  // 내역 탭을 열어 effect가 첫 페이지를 시작했지만, loading=true가 커밋되기 전에 저장 성공이 같은 렌더에 반영된다
  screen.commit();
  assert.equal(screen.requests.length, 1);
  void screen.loader.restart();
  screen.commit();
  assert.equal(screen.requests[0].signal?.aborted, true);
  assert.equal(screen.requests.length, 2, "effect 의존성이 그대로여도 새 첫 페이지 요청이 나간다");
  assert.equal(screen.requests[1].signal?.aborted, false);

  screen.requests[1].resolve(pageOf(mine(31, "새 문의")));
  await settle();
  screen.commit();
  assert.deepEqual(screen.history().items.map((item) => item.title), ["새 문의"]);
  assert.equal(screen.history().loading, false, "‘불러오고 있어요’에 멈추지 않는다");
});

test("#956-S1 목록을 비운 뒤 늦게 온 \"더 보기\" 응답은 새 목록 뒤에 붙지 않는다", async () => {
  const screen = historyScreen();
  screen.commit();
  screen.requests[0].resolve({ items: [mine(30, "예전 문의")], page: 0, totalPages: 2 });
  await settle();
  void screen.loader.more(1);
  void screen.loader.restart();
  screen.commit();
  assert.equal(screen.requests.length, 3);
  screen.requests[2].resolve(pageOf(mine(31, "새 문의"), mine(30, "예전 문의")));
  await settle();
  screen.requests[1].resolve({ items: [mine(20, "둘째 페이지")], page: 1, totalPages: 2 });
  await settle();
  screen.commit();
  assert.deepEqual(screen.history().items.map((item) => item.title), ["새 문의", "예전 문의"]);
});

test("#956-S1 공백만 있는 제목과 2,001자 내용은 보내지 않고, 길이는 서버처럼 코드 포인트로 센다", async () => {
  const draft = { category: "SERVICE" as const, title: "제목", content: "내용" };
  assert.equal(inquiryDraftProblem(draft), null);
  assert.equal(inquiryDraftProblem({ ...draft, title: " 　 " }), "제목은 1~100자로 입력해 주세요.");
  assert.equal(inquiryDraftProblem({ ...draft, title: "😀".repeat(100) }), null, "이모지 100개는 100자다");
  assert.equal(inquiryDraftProblem({ ...draft, title: "😀".repeat(101) }), "제목은 1~100자로 입력해 주세요.");
  assert.equal(inquiryDraftProblem({ ...draft, content: "가".repeat(2000) }), null);
  assert.equal(inquiryDraftProblem({ ...draft, content: "가".repeat(2001) }), "내용은 1~2,000자로 입력해 주세요.");
  assert.equal(inquiryDraftProblem({ ...draft, content: "\n \n" }), "내용은 1~2,000자로 입력해 주세요.");
  assert.equal(inquiryLength("  😀가 "), 2);

  const { calls, api } = inquiryHttp(() => inquiryDto());
  assert.equal(await codeOf(api.submit({ ...draft, title: "   " })), "VALIDATION");
  assert.equal(await codeOf(api.submit({ ...draft, content: "가".repeat(2001) })), "VALIDATION");
  assert.deepEqual(calls, [], "틀린 입력은 요청하지 않는다");
});

test("#956-S3 답변 완료 문의는 답변과 답변 시각을 한국 시간으로 보이고, 종료된 문의는 종료 안내를 쓴다", async () => {
  const { api } = inquiryHttp(() => ({
    items: [
      inquiryDto({ status: "ANSWERED", answer: "확인해 보니 고쳐졌어요.", answeredAt: "2026-12-08T06:30:00Z" }),
      inquiryDto({ inquiryId: 29, category: "LOCATION_WITHDRAWAL", status: "CLOSED" }),
    ],
    page: 0, size: 20, totalElements: 2, totalPages: 1,
  }));
  const [answered, closed] = (await api.listMine(0)).items;
  assert.equal(answered.status, "ANSWERED");
  assert.equal(answered.answer, "확인해 보니 고쳐졌어요.");
  assert.equal(formatInquiryTime(answered.answeredAt!), "2026.12.08 15:30");
  assert.equal(formatInquiryTime(answered.createdAt), "2026.12.08 14:03");
  assert.equal(INQUIRY_STATUS_LABELS[closed.status], "답변 없이 종료");
  assert.equal(inquiryCategoryLabel(closed.category), "위치정보 동의 철회", "나중에 받을 유형도 내역에서는 이름으로 보인다");
  assert.equal(CLOSED_INQUIRY_NOTICE, "탈퇴 처리 중이라 답변 없이 종료된 문의예요. 필요하면 다시 문의해 주세요.");
});

test("#956-S6 보내기 실패는 401이면 로그인 안내, 400이면 서버 문구, 나머지는 다시 보내기 안내이고 다시 보내면 같은 본문을 보낸다", async () => {
  const fallback = "문의를 보내지 못했어요. 잠시 뒤 다시 보내 주세요.";
  assert.deepEqual(inquiryFailure(new ApiError(401, "UNAUTHORIZED", "로그인이 필요합니다."), fallback),
    { kind: "login-required" });
  assert.deepEqual(inquiryFailure(new ApiError(400, "VALIDATION", "쓸 수 없는 문자가 있어요."), fallback),
    { kind: "message", message: "쓸 수 없는 문자가 있어요." });
  for (const cause of [new ApiError(500, "INTERNAL_ERROR", "서버 오류"), new TypeError("Failed to fetch"),
    new ApiError(403, "FORBIDDEN", "권한 없음")]) {
    assert.deepEqual(inquiryFailure(cause, fallback), { kind: "message", message: fallback });
  }

  let attempt = 0;
  const { calls, api } = inquiryHttp(() => (++attempt === 1 ? new ApiError(500, "INTERNAL_ERROR", "서버 오류") : inquiryDto()));
  const draft = { category: "BUG" as const, title: "오류 제보", content: "사진이 안 올라가요" };
  assert.equal(await codeOf(api.submit(draft)), "INTERNAL_ERROR");
  await api.submit(draft);
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[1], calls[0], "다시 보내기는 같은 유형·제목·내용으로 요청한다");
});

test("#956-S1 응답 모양이 다르면 INVALID_RESPONSE이고, 잘못된 page는 요청하지 않는다", async () => {
  for (const bad of [
    inquiryDto({ inquiryId: "31" }), inquiryDto({ inquiryId: 0 }), inquiryDto({ status: "DONE" }),
    inquiryDto({ title: null }), inquiryDto({ createdAt: "어제" }), inquiryDto({ answer: 1 }), null, [],
  ]) {
    const { api } = inquiryHttp(() => bad);
    assert.equal(await codeOf(api.submit({ category: "ETC", title: "제목", content: "내용" })), "INVALID_RESPONSE",
      JSON.stringify(bad));
  }
  const { calls, api } = inquiryHttp(() => ({ items: "x", page: 0, totalPages: 0 }));
  assert.equal(await codeOf(api.listMine(0)), "INVALID_RESPONSE");
  assert.equal(await codeOf(api.listMine(-1)), "VALIDATION");
  assert.equal(await codeOf(api.listMine(1.5)), "VALIDATION");
  assert.equal(calls.length, 1);
});

test("#956-S8 위치 철회 유형은 접수를 연 뒤에만 회원이 고를 수 있고, 제목을 채워 두고 내용 없이 보낼 수 있으며, 저장된 위치 삭제 여부를 함께 보낸다", async () => {
  assert.equal(LOCATION_WITHDRAWAL_QUERY, "location", "접수를 연 뒤 문의 주소에서 위치 철회 유형을 미리 고르는 값이다");
  // 서버 접수 스위치를 켜기 전에는 회원이 위치 철회를 고를 수 없다. 켜면 유형 목록에 더해진다 (PR #1011 리뷰)
  assert.equal(LOCATION_WITHDRAWAL_OPEN, false, "위치 동의 확인과 삭제 처리기를 배포 환경에서 확인하기 전에는 닫아 둔다");
  assert.deepEqual(memberInquiryCategories().map(([value]) => value), ["SERVICE", "BUG", "ACCOUNT", "ETC"]);
  assert.deepEqual(memberInquiryCategories(true).map(([value]) => value), ["SERVICE", "BUG", "ACCOUNT", "LOCATION_WITHDRAWAL", "ETC"]);
  assert.equal(inquiryCategoryLabel("LOCATION_WITHDRAWAL"), "위치정보 동의 철회");
  // 위치 철회로 바꾸면 빈 제목만 채우고, 다른 유형으로 바꾸면 채워 둔 제목만 비운다
  assert.equal(titleForCategory("LOCATION_WITHDRAWAL", ""), LOCATION_WITHDRAWAL_TITLE);
  assert.equal(titleForCategory("LOCATION_WITHDRAWAL", " "), LOCATION_WITHDRAWAL_TITLE);
  assert.equal(titleForCategory("LOCATION_WITHDRAWAL", "직접 쓴 제목"), "직접 쓴 제목");
  assert.equal(titleForCategory("SERVICE", LOCATION_WITHDRAWAL_TITLE), "");
  assert.equal(titleForCategory("SERVICE", "직접 쓴 제목"), "직접 쓴 제목");

  const withdrawal = { category: "LOCATION_WITHDRAWAL", title: LOCATION_WITHDRAWAL_TITLE } as const;
  assert.equal(inquiryDraftProblem({ ...withdrawal, content: "" }), null, "위치 철회는 내용을 비워도 된다");
  assert.equal(inquiryDraftProblem({ ...withdrawal, content: "😀".repeat(2000) }), null);
  assert.equal(inquiryDraftProblem({ ...withdrawal, content: "가".repeat(2001) }), "내용은 2,000자까지 입력해 주세요.");
  assert.equal(inquiryDraftProblem({ ...withdrawal, title: " ", content: "" }), "제목은 1~100자로 입력해 주세요.");
  assert.equal(inquiryDraftProblem({ category: "SERVICE", title: "문의", content: "" }), "내용은 1~2,000자로 입력해 주세요.",
    "다른 유형은 지금처럼 내용이 필요하다");

  const { calls, api } = inquiryHttp(() => inquiryDto({ category: "LOCATION_WITHDRAWAL", title: LOCATION_WITHDRAWAL_TITLE, content: "" }));
  const created = await api.submit({ ...withdrawal, content: "  ", eraseStoredLocations: true });
  await api.submit({ ...withdrawal, content: "", eraseStoredLocations: false });
  await api.submit({ ...withdrawal, content: "" });
  await api.submit({ category: "SERVICE", title: "문의", content: "내용", eraseStoredLocations: true });
  assert.deepEqual(calls.map((call) => call.body), [
    { category: "LOCATION_WITHDRAWAL", title: LOCATION_WITHDRAWAL_TITLE, content: "", eraseStoredLocations: true },
    { category: "LOCATION_WITHDRAWAL", title: LOCATION_WITHDRAWAL_TITLE, content: "", eraseStoredLocations: false },
    { category: "LOCATION_WITHDRAWAL", title: LOCATION_WITHDRAWAL_TITLE, content: "", eraseStoredLocations: false },
    { category: "SERVICE", title: "문의", content: "내용" },
  ], "위치 철회만 eraseStoredLocations를 싣고, 고르지 않았으면 false다. 다른 유형에 실으면 서버가 400으로 거절한다");
  assert.equal(created.status, "WAITING");
  assert.equal(inquiryCategoryLabel(created.category), "위치정보 동의 철회");

  // 서버 스위치가 꺼져 있으면 400과 서버 문구다. 입력은 화면에 남는다
  const { api: off } = inquiryHttp(() => new ApiError(400, "VALIDATION", "문의 유형을 선택해 주세요."));
  const failure = await off.submit({ ...withdrawal, content: "", eraseStoredLocations: true }).catch((cause) => cause);
  assert.deepEqual(inquiryFailure(failure, "실패"), { kind: "message", message: "문의 유형을 선택해 주세요." });
});
