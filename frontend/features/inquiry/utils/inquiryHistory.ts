import type { MyInquiry, MyInquiryPage } from "../api/inquiryApi.ts";

// 내 문의 내역 한 화면의 상태. page -1은 아직 첫 페이지를 받지 않았다는 뜻이다 (#956-R2)
export type InquiryHistory = {
  items: MyInquiry[];
  page: number;
  totalPages: number;
  loading: boolean;
  error: string;
};

export const EMPTY_INQUIRY_HISTORY: InquiryHistory = { items: [], page: -1, totalPages: 0, loading: false, error: "" };

// 첫 페이지를 새로 읽어야 하는지. 읽는 중이거나 실패를 보이는 중이면 다시 부르지 않는다
export function needsFirstInquiryPage(history: InquiryHistory) {
  return history.page < 0 && !history.loading && !history.error;
}

type ListMine = (page: number, signal?: AbortSignal) => Promise<MyInquiryPage>;
type Update = (change: (previous: InquiryHistory) => InquiryHistory) => void;
// 실패 원인을 화면 문구로 바꾼다. 로그인 화면으로 보냈으면 null을 돌려준다
type Failure = (cause: unknown) => string | null;

// 내 문의 내역 조회 순서 (#956-S1). 첫 페이지와 "더 보기"는 같은 세대 번호를 쓴다.
// restart()는 진행 중인 조회를 끊고 목록을 비운 뒤 첫 페이지를 바로 다시 읽는다. 보내기 중 내역 탭을 열어
// 저장 전에 시작한 조회가 저장 뒤에 도착해도 버려지고, 새로 읽은 목록에서 새 문의가 맨 위에 보인다.
// 다시 읽기를 화면 effect에 맡기지 않는다. effect가 첫 페이지를 시작한 렌더가 커밋되기 전에 비우면
// effect 의존성이 그대로라 다시 실행되지 않고 '불러오고 있어요'에 멈추기 때문이다 (PR #982 리뷰)
export class InquiryHistoryLoader {
  private generation = 0;
  private controller: AbortController | null = null;
  private readonly listMine: ListMine;
  private readonly update: Update;
  private readonly failure: Failure;

  constructor(listMine: ListMine, update: Update, failure: Failure) {
    this.listMine = listMine;
    this.update = update;
    this.failure = failure;
  }

  first() {
    return this.load(0, () => ({ ...EMPTY_INQUIRY_HISTORY, loading: true }), (_, result) => ({
      items: result.items,
      page: result.page,
      totalPages: result.totalPages,
      loading: false,
      error: "",
    }));
  }

  more(page: number) {
    return this.load(
      page,
      (previous) => ({ ...previous, loading: true, error: "" }),
      (previous, result) => ({
        items: [...previous.items, ...result.items],
        page: result.page,
        totalPages: result.totalPages,
        loading: false,
        error: "",
      }),
    );
  }

  restart() {
    return this.first();
  }

  // 화면을 떠날 때 진행 중인 조회를 끊는다
  cancel() {
    this.generation++;
    this.controller?.abort();
    this.controller = null;
  }

  private async load(
    page: number,
    start: (previous: InquiryHistory) => InquiryHistory,
    done: (previous: InquiryHistory, result: MyInquiryPage) => InquiryHistory,
  ) {
    this.cancel();
    const current = this.generation;
    const controller = new AbortController();
    this.controller = controller;
    this.update(start);
    try {
      const result = await this.listMine(page, controller.signal);
      if (current !== this.generation) return;
      this.controller = null;
      this.update((previous) => done(previous, result));
    } catch (cause) {
      if (current !== this.generation) return;
      this.controller = null;
      const message = this.failure(cause);
      if (message !== null) this.update((previous) => ({ ...previous, loading: false, error: message }));
    }
  }
}
