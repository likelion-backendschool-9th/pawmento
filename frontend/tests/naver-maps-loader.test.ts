import test from "node:test";
import assert from "node:assert/strict";
import { loadNaverMaps, type NaverMapsApi } from "../features/map/utils/naverMaps.ts";

test("#444-S6 [외부] 응답 없는 SDK 요청을 종료하고 재시도에서 새 스크립트로 지도를 불러온다", async context => {
  const windowDescriptor = Object.getOwnPropertyDescriptor(globalThis, "window");
  const documentDescriptor = Object.getOwnPropertyDescriptor(globalThis, "document");
  context.after(() => {
    if (windowDescriptor) Object.defineProperty(globalThis, "window", windowDescriptor);
    else Reflect.deleteProperty(globalThis, "window");
    if (documentDescriptor) Object.defineProperty(globalThis, "document", documentDescriptor);
    else Reflect.deleteProperty(globalThis, "document");
  });
  context.mock.timers.enable({ apis: ["setTimeout"] });
  const browser: { naver?: { maps: NaverMapsApi } } = {};
  const scripts: { src: string; async: boolean; onload: (() => void) | null; onerror: (() => void) | null; removed: boolean; remove(): void }[] = [];
  Object.defineProperty(globalThis, "window", { configurable: true, value: browser });
  Object.defineProperty(globalThis, "document", { configurable: true, value: {
    createElement: () => ({ src: "", async: false, onload: null, onerror: null, removed: false, remove() { this.removed = true; } }),
    head: { appendChild: (script: typeof scripts[number]) => { scripts.push(script); } },
  } });
  const first = loadNaverMaps("loader-test");
  const lateLoad = scripts[0].onload!;
  const rejected = assert.rejects(first, /지도를 불러오지 못했어요/);
  context.mock.timers.tick(10000);
  await rejected;
  assert.equal(scripts[0].removed, true);
  assert.equal(scripts[0].onload, null);
  assert.equal(scripts[0].onerror, null);
  const retry = loadNaverMaps("loader-test");
  assert.equal(scripts.length, 2, "대기 중이던 스크립트를 재사용하지 않고 새 외부 요청을 시작한다");
  assert.notEqual(scripts[1].src, scripts[0].src, "진행 중인 이전 URL과 요청이 합쳐지지 않는다");
  lateLoad();
  const maps = {} as NaverMapsApi;
  browser.naver = { maps };
  scripts[1].onload!();
  assert.equal(await retry, maps);
  assert.equal(await loadNaverMaps("loader-test"), maps);
  assert.equal(scripts.length, 2, "성공 후에는 로드된 SDK를 사용한다");
});
