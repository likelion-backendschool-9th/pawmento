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

export function isSamePage(from: string, to: string) {
  const previous = new URL(from), next = new URL(to);
  return previous.origin === next.origin && previous.pathname === next.pathname && previous.search === next.search;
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
  function syncSamePage() {
    const next = position(history.state);
    if (next === null) {
      // 네이티브 # 링크는 pushState를 거치지 않는다. 새 해시 항목만 표시하고
      // 이전 항목을 덮어쓰지 않으며 Next의 메타데이터도 새 항목에 이어 준다.
      const nextIndex = current.index + 1;
      const state = { ...(current.state && typeof current.state === "object" ? current.state : {}), ...(history.state && typeof history.state === "object" ? history.state : {}) };
      current.writing = true;
      try { replace.call(history, stamp(state, nextIndex), "", target.location.href); }
      finally { current.writing = false; }
      current.index = nextIndex;
    } else current.index = next;
    current.url = target.location.href; current.state = history.state;
  }
  const hash = () => {
    if (!current.restoring && current.url !== target.location.href && isSamePage(current.url, target.location.href)) syncSamePage();
  };
  const pop = (event: PopStateEvent) => {
    const next = position(event.state);
    if (current.restoring) {
      event.stopImmediatePropagation();
      if (next === current.index) current.restoring = false;
      else if (next !== null) history.go(current.index - next);
      else { replace.call(history, current.state, "", current.url); current.restoring = false; }
      return;
    }
    // 해시만 달라지면 같은 폼이다. 초안을 폐기할 이동이 아니므로 확인하지 않는다.
    if (isSamePage(current.url, target.location.href)) { syncSamePage(); return; }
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
  target.addEventListener("hashchange", hash);
  if (target.__pawmentoHistoryBridgeReady) target.__pawmentoGuardPopState = pop;
  else target.addEventListener("popstate", pop, true);
  return () => {
    if (target.__pawmentoGuardPopState === pop) delete target.__pawmentoGuardPopState;
    target.removeEventListener("popstate", pop, true);
    target.removeEventListener("hashchange", hash);
    if (history.pushState === pushState) history.pushState = push;
    if (history.replaceState === replaceState) history.replaceState = replace;
  };
}
