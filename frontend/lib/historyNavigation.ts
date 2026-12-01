declare global {
  interface Window {
    __pawmentoHistoryBridgeReady?: boolean;
    __pawmentoGuardPopState?: (event: PopStateEvent) => void;
  }
}
const positionKey = "__pawmentoHistoryPosition";
type Position = { index: number; url: string; state: unknown; writing: boolean; restoring: boolean };
// StrictMode 재설치나 Next가 보관한 이전 history 메서드도 같은 위치를 갱신한다.
const positions = new WeakMap<Window, Position>();
function position(state: unknown): number | null {
  const value = state && typeof state === "object" ? (state as Record<string, unknown>)[positionKey] : null;
  return typeof value === "number" && Number.isSafeInteger(value) ? value : null;
}

/** Next의 history state를 보존하면서 같은 문서의 뒤로/앞으로 이동을 확인한다. */
export function guardHistoryNavigation(target: Window, confirmNavigation: () => boolean) {
  const { history } = target;
  const push = history.pushState, replace = history.replaceState;
  let tracked = positions.get(target);
  if (!tracked) {
    tracked = { index: position(history.state) ?? 0, url: target.location.href, state: history.state, writing: false, restoring: false };
    positions.set(target, tracked);
  }
  const current = tracked;
  const stamp = (state: unknown, next: number) => ({ ...(state && typeof state === "object" ? state : {}), [positionKey]: next });
  function pushState(this: History, state: unknown, unused: string, url?: string | URL | null) {
    if (current.writing) return push.call(this, state, unused, url);
    const next = current.index + 1;
    current.writing = true;
    try { push.call(this, stamp(state, next), unused, url); }
    finally { current.writing = false; }
    current.index = next; current.url = target.location.href; current.state = history.state;
  }
  function replaceState(this: History, state: unknown, unused: string, url?: string | URL | null) {
    if (current.writing) return replace.call(this, state, unused, url);
    current.writing = true;
    try { replace.call(this, stamp(state, current.index), unused, url); }
    finally { current.writing = false; }
    current.url = target.location.href; current.state = history.state;
  }
  replaceState.call(history, history.state, "", target.location.href);
  history.pushState = pushState;
  history.replaceState = replaceState;
  const pop = (event: PopStateEvent) => {
    const next = position(event.state);
    if (current.restoring) {
      event.stopImmediatePropagation();
      if (next === current.index) current.restoring = false;
      else if (next !== null) history.go(current.index - next);
      else { replace.call(history, current.state, "", current.url); current.restoring = false; }
      return;
    }
    if (!confirmNavigation()) {
      event.stopImmediatePropagation();
      if (next !== null && next !== current.index) {
        current.restoring = true;
        history.go(current.index - next);
      } else {
        replace.call(history, current.state, "", current.url);
      }
      return;
    }
    current.index = next ?? current.index;
    current.url = target.location.href; current.state = history.state;
  };
  // beforeInteractive 중계가 Next보다 먼저 등록된다. 단독 사용/검사는 직접 등록한다.
  if (target.__pawmentoHistoryBridgeReady) target.__pawmentoGuardPopState = pop;
  else target.addEventListener("popstate", pop, true);
  return () => {
    if (target.__pawmentoGuardPopState === pop) delete target.__pawmentoGuardPopState;
    target.removeEventListener("popstate", pop, true);
    if (history.pushState === pushState) history.pushState = push;
    if (history.replaceState === replaceState) history.replaceState = replace;
  };
}
