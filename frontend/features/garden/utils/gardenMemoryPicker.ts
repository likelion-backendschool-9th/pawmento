import type { GardenMemoryExclude, GardenMemoryResult, ServerGardenMemory } from "../types/GardenMemory.ts";

/** 서버 세션의 정원 나비 기억 고르기(#692-S9). 나비를 누를 때만 한 번 부르고, 방금 받은 기억을 다음 요청의 exclude로 보낸다.
 * 아이·계정이 바뀌거나 모달을 떠난 뒤 늦게 온 응답은 쓰지 않는다 */
export type GardenMemoryState =
  // "다른 기억"을 불러오는 동안은 같은 아이의 직전 기억을 그대로 보인다(#740 리뷰)
  | { status: "idle" } | { status: "loading"; memory?: ServerGardenMemory } | { status: "failed" } | { status: "empty" }
  | { status: "ready"; memory: ServerGardenMemory };
export type GardenMemorySource = {
  random(petId: string, exclude?: GardenMemoryExclude | null, signal?: AbortSignal): Promise<GardenMemoryResult>;
};

export function createGardenMemoryPicker(source: GardenMemorySource) {
  let key: string | null = null;
  let previous: GardenMemoryExclude | null = null;
  let running: AbortController | null = null;
  let state: GardenMemoryState = { status: "idle" };
  const listeners = new Set<() => void>();
  function set(next: GardenMemoryState) { state = next; listeners.forEach((listener) => listener()); }
  function stop() { running?.abort(); running = null; }

  return {
    /** 이 계정·아이의 기억 하나를 고른다. 다른 계정·아이로 바뀌었으면 직전 기억을 잊는다 */
    reveal(accountId: string, petId: string) {
      const next = `${accountId}:${petId}`;
      const shown = key === next && (state.status === "ready" || state.status === "loading") ? state.memory : undefined;
      if (key !== next) { key = next; previous = null; }
      stop();
      const controller = new AbortController();
      running = controller;
      set(shown ? { status: "loading", memory: shown } : { status: "loading" });
      void source.random(petId, previous, controller.signal).then((result) => {
        if (running !== controller || key !== next) return;
        running = null;
        if (result.memory) previous = { type: result.memory.type, id: result.memory.id };
        set(result.memory ? { status: "ready", memory: result.memory } : { status: "empty" });
      }, () => {
        if (running !== controller || key !== next) return;
        running = null;
        set({ status: "failed" });
      });
    },
    /** 모달이나 화면을 떠나면 진행 중인 요청을 버린다. 직전 기억은 같은 아이에서 다시 열 때 제외에 쓴다 */
    close() { stop(); set({ status: "idle" }); },
    /** 아이·계정 화면을 떠나면 직전 기억도 잊는다 */
    reset() { stop(); key = null; previous = null; set({ status: "idle" }); },
    getSnapshot: () => state,
    subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener); }; },
  };
}
