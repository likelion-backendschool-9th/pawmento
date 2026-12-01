import test from "node:test";
import assert from "node:assert/strict";
import { guardHistoryNavigation } from "../lib/historyNavigation.ts";
import { createUnsavedChangesGuard } from "../lib/unsavedChanges.ts";

test("#413-S6 뒤로/앞으로 이탈 취소는 현재 URL·Next state·히스토리를 보존하고 승인만 전달한다", () => {
  const target = new EventTarget();
  const location = { href: "https://local.test/diary" };
  let cursor = 0, allow = false, prompts = 0, routed = 0;
  const entries = [{ url: location.href, state: { __NA: true, tree: ["diary"] } as unknown }];
  const history = {
    get state() { return entries[cursor].state; },
    pushState(state: unknown, _unused: string, url: string) {
      entries.splice(++cursor); entries.push({ state, url }); location.href = url;
    },
    replaceState(state: unknown, _unused: string, url: string) { entries[cursor] = { state, url }; location.href = url; },
    go(delta: number) {
      const next = cursor + delta;
      if (next < 0 || next >= entries.length) return;
      cursor = next; location.href = entries[cursor].url;
      const event = new Event("popstate"); Object.defineProperty(event, "state", { value: history.state });
      target.dispatchEvent(event);
    },
  };
  Object.assign(target, { history, location });
  const guard = createUnsavedChangesGuard(() => { prompts++; return allow; });
  const stop = guardHistoryNavigation(target as unknown as Window, guard.confirmNavigation);
  // 실제 Next 캡처/버블 순서는 브라우저에서 별도로 확인한다.
  target.addEventListener("popstate", () => { routed++; });
  history.pushState({ __NA: true, tree: ["new"] }, "", "https://local.test/diary/new");
  const unregister = guard.register();
  history.go(-1);
  assert.equal(location.href, "https://local.test/diary/new");
  assert.deepEqual((history.state as { tree: string[] }).tree, ["new"]);
  assert.equal(entries.length, 2); assert.equal(routed, 0); assert.equal(prompts, 1);
  history.go(-1); assert.equal(prompts, 2); assert.equal(cursor, 1);
  allow = true; history.go(-1); assert.equal(cursor, 0); assert.equal(routed, 1);
  allow = false; history.go(1); assert.equal(cursor, 0); assert.equal(routed, 1);
  unregister(); history.go(1); assert.equal(cursor, 1); assert.equal(routed, 2);
  // Next가 이전에 캡처한 메서드를 StrictMode 재설치 뒤 다시 사용해도 위치를 공유한다.
  const retainedPush = history.pushState, retainedReplace = history.replaceState;
  stop();
  const stopAgain = guardHistoryNavigation(target as unknown as Window, guard.confirmNavigation);
  history.pushState = retainedPush; history.replaceState = retainedReplace;
  history.pushState({ __NA: true, tree: ["edit"] }, "", "https://local.test/diary/edit");
  const unregisterAgain = guard.register();
  history.go(-1);
  assert.equal(location.href, "https://local.test/diary/edit");
  assert.equal(cursor, 2); assert.equal(entries.length, 3); assert.equal(routed, 2);
  unregisterAgain(); stopAgain();
});
