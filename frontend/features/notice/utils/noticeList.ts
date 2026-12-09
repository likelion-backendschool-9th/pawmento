import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { MemberNotice, MemberNoticeSlice } from "../api/noticeApi.ts";

// 회원 공지 목록 한 화면의 상태 (#1065-R7). loaded는 첫 묶음을 한 번이라도 받았는지다.
// nextCursor가 있으면 목록 끝에 도달했을 때 다음 묶음을 읽을 수 있다.
export type NoticeList = {
  items: MemberNotice[];
  nextCursor: string | null;
  loaded: boolean;
  loading: boolean;
  error: string;
};

export const EMPTY_NOTICE_LIST: NoticeList = { items: [], nextCursor: null, loaded: false, loading: false, error: "" };

export const NOTICE_LOAD_FAILED = "공지사항을 불러오지 못했어요.";

// 이미 보이는 공지 ID가 다시 오면 한 번만 보인다 (#1065-R7)
export function appendNotices(previous: MemberNotice[], incoming: MemberNotice[]) {
  const seen = new Set(previous.map((notice) => notice.noticeId));
  return [...previous, ...incoming.filter((notice) => !seen.has(notice.noticeId))];
}

type List = (cursor: string | null, signal?: AbortSignal) => Promise<MemberNoticeSlice>;
type Update = (change: (previous: NoticeList) => NoticeList) => void;

// 첫 묶음과 다음 묶음의 요청을 세대 번호로 구분한다. 화면을 떠나거나 새로 읽기 시작하면 늦게 온 응답은 버린다.
// 실패하면 목록은 그대로 두고 문구를 보인다. 다시 시도는 실패한 요청을 같은 커서로 다시 보낸다 (#1065-S6)
export class NoticeListLoader {
  private generation = 0;
  private controller: AbortController | null = null;
  private readonly list: List;
  private readonly update: Update;
  private readonly onLoginRequired: () => void;

  constructor(list: List, update: Update, onLoginRequired: () => void) {
    this.list = list;
    this.update = update;
    this.onLoginRequired = onLoginRequired;
  }

  first() {
    return this.load(null, () => ({ ...EMPTY_NOTICE_LIST, loading: true }), (_, result) => ({
      items: appendNotices([], result.items),
      nextCursor: result.nextCursor,
      loaded: true,
      loading: false,
      error: "",
    }));
  }

  more(cursor: string) {
    return this.load(
      cursor,
      (previous) => ({ ...previous, loading: true, error: "" }),
      (previous, result) => ({
        items: appendNotices(previous.items, result.items),
        nextCursor: result.nextCursor,
        loaded: true,
        loading: false,
        error: "",
      }),
    );
  }

  // 첫 묶음을 받지 못했으면 첫 묶음을, 받았으면 지금 커서로 다음 묶음을 다시 읽는다
  retry(state: NoticeList) {
    if (!state.loaded) return this.first();
    if (state.nextCursor !== null) return this.more(state.nextCursor);
    return Promise.resolve();
  }

  cancel() {
    this.generation++;
    this.controller?.abort();
    this.controller = null;
  }

  private async load(
    cursor: string | null,
    start: (previous: NoticeList) => NoticeList,
    done: (previous: NoticeList, result: MemberNoticeSlice) => NoticeList,
  ) {
    this.cancel();
    const current = this.generation;
    const controller = new AbortController();
    this.controller = controller;
    this.update(start);
    try {
      const result = await this.list(cursor, controller.signal);
      if (current !== this.generation) return;
      this.controller = null;
      this.update((previous) => done(previous, result));
    } catch (cause) {
      if (current !== this.generation) return;
      this.controller = null;
      if (loginRequired(cause)) {
        this.onLoginRequired();
        return;
      }
      this.update((previous) => ({ ...previous, loading: false, error: NOTICE_LOAD_FAILED }));
    }
  }
}

// 문의하기(inquiryFailure)와 같이 오류 코드로 본다. 상태만 401인 응답도 로그인 안내로 보낸다
function loginRequired(cause: unknown) {
  if (!(cause instanceof ApplicationError)) return false;
  return cause.code === "UNAUTHORIZED" || ("status" in cause && cause.status === 401);
}

const kst = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

function kstParts(iso: string) {
  return Object.fromEntries(kst.formatToParts(new Date(iso)).map(({ type, value }) => [type, value]));
}

// 목록의 작성 날짜: 한국 시간 yyyy.MM.dd (#1065-R7)
export function formatNoticeDate(iso: string) {
  const parts = kstParts(iso);
  return `${parts.year}.${parts.month}.${parts.day}`;
}

// 펼친 공지의 등록·수정 시각: 한국 시간 yyyy.MM.dd HH:mm (#1065-R7)
export function formatNoticeTime(iso: string) {
  const parts = kstParts(iso);
  return `${parts.year}.${parts.month}.${parts.day} ${parts.hour}:${parts.minute}`;
}
