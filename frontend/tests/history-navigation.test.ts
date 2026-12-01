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
  const beforeHashPrompts = prompts;
  const originalEntry = structuredClone(entries[cursor]);
  // 네이티브 skip 링크가 만든 항목: pushState를 거치지 않고 state가 비어 있다.
  entries.splice(++cursor); entries.push({ state: null, url: "https://local.test/diary/edit#main" });
  location.href = entries[cursor].url;
  target.dispatchEvent(new Event("hashchange"));
  assert.deepEqual(entries[cursor - 1], originalEntry);
  assert.deepEqual((history.state as { tree: string[] }).tree, ["edit"]);
  history.go(-1); assert.equal(location.href, "https://local.test/diary/edit");
  history.go(1); assert.equal(location.href, "https://local.test/diary/edit#main");
  assert.equal(prompts, beforeHashPrompts, "해시 이동은 폼 이탈로 보지 않음");
  history.go(-2);
  assert.equal(location.href, "https://local.test/diary/edit#main");
  assert.equal(cursor, 3); assert.equal(entries.length, 4);
  assert.deepEqual(entries[cursor - 1], originalEntry, "취소가 이전 항목을 덮어쓰지 않음");
  allow = true;
  history.go(-1); assert.equal(location.href, "https://local.test/diary/edit");
  history.go(-1); assert.equal(location.href, "https://local.test/diary/new");
  unregisterAgain(); stopAgain();
});
