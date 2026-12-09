import assert from "node:assert/strict";
import test from "node:test";
import { createNoticeApi, type MemberNoticeSlice } from "../features/notice/api/noticeApi.ts";
import {
  EMPTY_NOTICE_LIST,
  formatNoticeDate,
  formatNoticeTime,
  NOTICE_LOAD_FAILED,
  NoticeListLoader,
  type NoticeList,
} from "../features/notice/utils/noticeList.ts";
import { ApiError, type ApiClient } from "../lib/http/apiClient.ts";

const noticeDto = (id: number, overrides: Record<string, unknown> = {}) => ({
  noticeId: id,
  title: `공지 ${id}`,
  body: `내용 ${id}`,
  createdAt: "2026-12-09T15:30:00Z",
  updatedAt: null,
  ...overrides,
});

function noticeHttp(respond: (path: string) => unknown) {
  const paths: string[] = [];
  const http = {
    get: async (path: string) => {
      paths.push(path);
      const result = respond(path);
      if (result instanceof Error) throw result;
      return result;
    },
  } as unknown as ApiClient;
  return { paths, api: createNoticeApi(http) };
}

// 화면의 setState처럼 바뀐 상태를 쌓는다
function listState() {
  let state: NoticeList = EMPTY_NOTICE_LIST;
  return {
    get: () => state,
    update: (change: (previous: NoticeList) => NoticeList) => {
      state = change(state);
    },
  };
}

test("#1065-S1 회원 공지를 첫 묶음으로 읽어 관리자 ID 없이 다루고, 등록 날짜와 펼친 시각을 한국 시간으로 보인다", async () => {
  const { paths, api } = noticeHttp(() => ({
    items: [noticeDto(2, { body: "첫 문단\n\n둘째 문단" }), noticeDto(1)],
    nextCursor: null,
  }));
  const slice = await api.list(null);
  assert.deepEqual(paths, ["/notices"]);
  assert.deepEqual(slice.items[0], {
    noticeId: "2",
    title: "공지 2",
    body: "첫 문단\n\n둘째 문단",
    createdAt: "2026-12-09T15:30:00Z",
    updatedAt: null,
  });
  assert.equal(slice.nextCursor, null);
  // UTC 15:30은 한국 시간으로 다음 날 00:30이다
  assert.equal(formatNoticeDate("2026-12-09T15:30:00Z"), "2026.12.10");
  assert.equal(formatNoticeTime("2026-12-09T15:30:00Z"), "2026.12.10 00:30");

  for (const broken of [{ items: [noticeDto(0)], nextCursor: null }, { items: [noticeDto(1)], nextCursor: "" },
    { items: [noticeDto(1, { createdAt: "어제" })], nextCursor: null }, { nextCursor: null }]) {
    const { api: brokenApi } = noticeHttp(() => broken);
    await assert.rejects(brokenApi.list(null), { code: "INVALID_RESPONSE" });
  }
});

test("#1065-S6 받은 커서로 다음 묶음을 이어 붙이고 겹친 공지는 한 번만 보인다. 실패하면 목록을 두고 다시 시도가 같은 커서로 읽는다 (고침 #1065: 목록 끝에서 자동으로 다음 묶음 조회)", async () => {
  const first: MemberNoticeSlice = {
    items: [1, 2].map((id) => ({ noticeId: String(id), title: `공지 ${id}`, body: "", createdAt: "2026-12-09T00:00:00Z", updatedAt: null })),
    nextCursor: "a+b/c",
  };
  const requests: (string | null)[] = [];
  let failNext = true;
  const state = listState();
  let loginRequired = 0;
  const loader = new NoticeListLoader(
    async (cursor) => {
      requests.push(cursor);
      if (cursor === null) return first;
      if (failNext) {
        failNext = false;
        throw new ApiError(500, "INTERNAL", "서버 오류");
      }
      return {
        items: [first.items[1], { ...first.items[0], noticeId: "3", title: "공지 3" }],
        nextCursor: null,
      };
    },
    state.update,
    () => loginRequired++,
  );

  await loader.first();
  assert.deepEqual(state.get().items.map((notice) => notice.noticeId), ["1", "2"]);
  assert.equal(state.get().nextCursor, "a+b/c");

  await loader.more("a+b/c");
  assert.equal(state.get().error, NOTICE_LOAD_FAILED);
  assert.deepEqual(state.get().items.map((notice) => notice.noticeId), ["1", "2"]);

  await loader.retry(state.get());
  assert.deepEqual(requests, [null, "a+b/c", "a+b/c"]);
  assert.deepEqual(state.get().items.map((notice) => notice.noticeId), ["1", "2", "3"]);
  assert.equal(state.get().nextCursor, null);
  assert.equal(state.get().error, "");

  // 커서는 해석하지 않고 주소에 안전하게 넣어 보낸다
  const { paths, api } = noticeHttp(() => ({ items: [], nextCursor: null }));
  await api.list("a+b/c");
  assert.deepEqual(paths, ["/notices?cursor=a%2Bb%2Fc"]);

  // 첫 묶음이 실패하면 다시 시도는 첫 묶음을 읽고, 401은 목록 대신 로그인 안내로 보낸다
  const failed = listState();
  const failing = new NoticeListLoader(async () => {
    throw new ApiError(500, "INTERNAL", "서버 오류");
  }, failed.update, () => loginRequired++);
  await failing.first();
  assert.equal(failed.get().loaded, false);
  assert.equal(failed.get().error, NOTICE_LOAD_FAILED);
  const signedOut = listState();
  await new NoticeListLoader(async () => {
    throw new ApiError(401, "UNAUTHORIZED", "로그인이 필요해요.");
  }, signedOut.update, () => loginRequired++).first();
  assert.equal(loginRequired, 1);
  assert.equal(signedOut.get().error, "");
});
