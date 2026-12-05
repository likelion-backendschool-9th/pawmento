import type { DiarySummary } from "../../diary/types/DiarySummary.ts";
import type { CurrentPrompt, QuestionMode, ServerAnswer } from "../../question/types/QuestionRead.ts";

/** 서버 세션 일상 홈의 카드별 불러오기(#692-R2·R3). 다이어리 요약과 질문은 서로 다른 요청이라 한쪽 실패가 다른 카드를 숨기지 않는다.
 * 아이나 계정이 바뀌면 이전 요청을 취소하고, 늦게 온 응답은 새 아이의 카드에 쓰지 않는다(#692-S5) */
export type CardState<T> = { status: "loading" } | { status: "ready"; value: T } | { status: "failed" };
export type QuestionCard = { prompt: CurrentPrompt["prompt"]; answer: ServerAnswer | null };
export type DailyHomeState = { key: string | null; summary: CardState<DiarySummary>; question: CardState<QuestionCard> };
export type DailyHomeSources = {
  summary(petId: string, signal?: AbortSignal): Promise<DiarySummary>;
  currentOnly(petId: string, mode: QuestionMode, signal?: AbortSignal): Promise<CurrentPrompt>;
  myAnswer(petId: string, promptId: string, memberId: string, signal?: AbortSignal): Promise<ServerAnswer | null>;
};
type Card = "summary" | "question";

const loading = { status: "loading" } as const;

export function createDailyHomeCards(sources: DailyHomeSources) {
  let target: { accountId: string; petId: string } | null = null;
  let state: DailyHomeState = { key: null, summary: loading, question: loading };
  const listeners = new Set<() => void>();
  const running: Partial<Record<Card, AbortController>> = {};

  function set(next: Partial<DailyHomeState>) { state = { ...state, ...next }; listeners.forEach((listener) => listener()); }
  function cancel(card: Card) { running[card]?.abort(); delete running[card]; }

  function load(card: Card) {
    if (!target) return;
    cancel(card);
    const { accountId, petId } = target, key = state.key, controller = new AbortController();
    running[card] = controller;
    set({ [card]: loading });
    // 질문 카드는 GET만 한다. 배정 전이면 질문 화면으로 가는 안내만 보인다(#692-S4)
    const request: Promise<DiarySummary | QuestionCard> = card === "summary"
      ? sources.summary(petId, controller.signal)
      : sources.currentOnly(petId, "ACTIVE", controller.signal).then(async ({ prompt }) => ({
        prompt, answer: prompt ? await sources.myAnswer(petId, prompt.promptId, accountId, controller.signal) : null,
      }));
    void request.then(
      (value) => { if (current(card, key, controller)) { delete running[card]; set({ [card]: { status: "ready", value } }); } },
      () => { if (current(card, key, controller)) { delete running[card]; set({ [card]: { status: "failed" } }); } },
    );
  }
  function current(card: Card, key: string | null, controller: AbortController) {
    return !controller.signal.aborted && state.key === key && running[card] === controller;
  }

  return {
    /** 이 계정·아이의 카드를 연다. 같은 계정·아이면 다시 부르지 않는다 */
    open(accountId: string, petId: string) {
      const key = `${accountId}:${petId}`;
      if (state.key === key) return;
      cancel("summary"); cancel("question");
      target = { accountId, petId };
      set({ key, summary: loading, question: loading });
      load("summary"); load("question");
    },
    retry(card: Card) { load(card); },
    close() {
      cancel("summary"); cancel("question");
      target = null;
      set({ key: null, summary: loading, question: loading });
    },
    getSnapshot: () => state,
    subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener); }; },
  };
}
