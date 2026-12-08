import assert from "node:assert/strict";
import test from "node:test";
import { observeWalk } from "../features/map/utils/observeWalk.ts";
import { keepWalkScreenAwake } from "../features/map/utils/keepWalkScreenAwake.ts";
import { serverWalkMapRoute } from "../features/map/utils/serverWalkMapRoute.ts";
import { createWalkSession } from "../features/map/walkSession.ts";
import { WalkRecorder } from "../features/map/utils/WalkRecorder.ts";
import { FLUSH_EVERY_POINTS, pathDistance } from "../features/map/utils/walk.ts";
import { routeSegments } from "../features/map/utils/walkRoutes.ts";
import type { ActiveWalk, Walk, WalkEnd, WalkPoint } from "../features/map/types/Walk.ts";

test("#636-S1 실계정 산책 경로에서 시작과 날짜별 기록을 구분한다", () => {
  assert.deepEqual(serverWalkMapRoute("/pets/10/map/walk"), { petId: "10", view: "outing", date: null });
  assert.deepEqual(serverWalkMapRoute("/pets/10/map/walks"), { petId: "10", view: "walks", date: null });
  assert.deepEqual(serverWalkMapRoute("/pets/10/map/walks/2026-12-05"), { petId: "10", view: "walks", date: "2026-12-05" });
  for (const path of ["/pets/10/map", "/pets/demo/map/walk", "/pets/10/map/walk/2026-12-05", "/places"]) {
    assert.equal(serverWalkMapRoute(path), null);
  }
});

function fakeTracking() {
  let time = 0;
  let tick: () => void = () => assert.fail("산책 타이머가 등록되지 않았어요.");
  let receive: PositionCallback = () => assert.fail("위치 감시가 등록되지 않았어요.");
  let reject: PositionErrorCallback | null | undefined;
  const cleaned: number[] = [];
  let registrations = 0;
  let timerStops = 0;
  return {
    now: () => time,
    interval(update: () => void) {
      tick = update;
      return () => { timerStops += 1; };
    },
    geolocation: {
      watchPosition(success: PositionCallback, error?: PositionErrorCallback | null) {
        registrations += 1;
        receive = success;
        reject = error;
        return registrations;
      },
      clearWatch(id: number) { cleaned.push(id); },
    },
    step(seconds: number) { time += seconds * 1000; tick(); },
    position({ longitude = 127, accuracy = 5, timestamp = time } = {}) {
      receive({ timestamp, coords: { latitude: 37.5, longitude, accuracy } } as GeolocationPosition);
    },
    denied() { reject?.({ code: 1, PERMISSION_DENIED: 1 } as GeolocationPositionError); },
    snapshot: () => ({ registrations, cleaned, timerStops }),
  };
}

test("#636-S1 단일 위치 감시에서 15초마다 같은 산책에 좌표를 모아 4개를 전송한다", async () => {
  const tracker = fakeTracking();
  const sent: Array<{ id: string; points: readonly WalkPoint[] }> = [];
  const recorder = new WalkRecorder({
    async start() { throw new Error("이미 시작된 산책을 사용해요."); },
    async addPoints(id, points) { sent.push({ id, points }); },
    async end() { throw new Error("이 테스트에서는 산책을 종료하지 않아요."); },
  }, "walk-10");
  let pending: Promise<void> | undefined;
  const elapsed: number[] = [];
  const stop = observeWalk({
    ...tracker,
    onTick: (time) => elapsed.push(time),
    onLocation() {},
    onPoint(point) {
      recorder.record(point);
      if (recorder.pendingCount >= FLUSH_EVERY_POINTS) pending = recorder.flush();
    },
  });

  tracker.position();
  for (let i = 0; i < 46; i += 1) {
    tracker.position();
    tracker.step(1);
  }
  await pending;
  assert.deepEqual(recorder.points.map((point) => Date.parse(point.recordedAt)), [0, 15000, 30000, 45000]);
  assert.equal(elapsed.at(-1), 46000);
  assert.deepEqual(sent.map(({ id, points }) => [id, points.length]), [["walk-10", 4]]);
  assert.equal(tracker.snapshot().registrations, 1);
  stop();
});

test("#733-S1 오래되거나 부정확한 위치와 순간 이동을 건너뛰고 정상 좌표를 다시 기록한다", () => {
  const tracker = fakeTracking();
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
  tracker.position();
  tracker.step(1);
  tracker.step(15);
  tracker.position({ timestamp: 0 });
  tracker.step(1);
  tracker.position({ accuracy: 36 });
  tracker.step(1);
  tracker.position({ longitude: 127.01 });
  tracker.step(1);
  tracker.position({ longitude: 127.0002, accuracy: 10, timestamp: 18_900 });
  tracker.position({ accuracy: 50, timestamp: 18_925 });
  tracker.position({ longitude: 181, timestamp: 18_950 });
  tracker.position({ longitude: 127.01, accuracy: 10 });
  tracker.step(1);
  assert.deepEqual(points.map(({ longitude, recordedAt }) => [longitude, Date.parse(recordedAt)]),
    [[127, 0], [127.0002, 18_900]]);
  assert.ok(pathDistance(points) > 0);
  stop();
});

test("#733-S2 신선한 정지 표본은 같은 좌표를 쓰고 작은 이동은 누적해 기록한다", () => {
  const tracker = fakeTracking();
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
  tracker.position();
  tracker.step(1);
  tracker.position({ longitude: 127.00004 });
  tracker.step(15);
  tracker.position({ longitude: 127.00008 });
  tracker.step(15);
  assert.deepEqual(points.map(({ longitude, recordedAt }) => [longitude, Date.parse(recordedAt)]),
    [[127, 0], [127, 1000], [127.00008, 16_000]]);
  stop();
});

test("#733-S2 inaccurate stationary drift adds no distance, while a clear step still records", () => {
  const tracker = fakeTracking();
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
  tracker.position({ accuracy: 25 });
  tracker.step(15);
  tracker.position({ longitude: 127.00027, accuracy: 25 });
  tracker.step(15);
  assert.equal(pathDistance(points), 0);
  tracker.position({ longitude: 127.0005, accuracy: 5 });
  tracker.step(15);
  assert.ok(pathDistance(points) > 40);
  stop();
});

test("#733-S2 steady slow out-and-back remains measurable with 25 m accuracy", () => {
  const tracker = fakeTracking();
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
  for (const step of [0, 1, 2, 3, 4, 3, 2, 1, 0]) {
    tracker.position({ longitude: 127 + step * 0.000085, accuracy: 25 });
    tracker.step(15);
  }
  assert.ok(pathDistance(points) > 59 && pathDistance(points) < 62);
  stop();
});

test("#733-S2 short 1 m/s out-and-back is recorded without accepting isolated jitter", () => {
  for (const [offsets, moved] of [[[0, 15, 30, 15, 0], true], [[0, 24, 0, -24, 0], false]] as const) {
    const tracker = fakeTracking();
    const points: WalkPoint[] = [];
    const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
    for (const offset of offsets) {
      tracker.position({ longitude: 127 + offset * 0.00001134, accuracy: 25 });
      tracker.step(15);
    }
    const meters = pathDistance(points);
    if (moved) assert.ok(meters > 59 && meters < 62);
    else assert.equal(meters, 0);
    stop();
  }
});

test("#733-S3 45초 공백과 권한 상실 뒤 새 구간만 연결하고 공백은 거리에서 제외한다", () => {
  const tracker = fakeTracking();
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
  tracker.position();
  tracker.step(1);
  tracker.step(44);
  tracker.position({ longitude: 127.1 });
  tracker.step(1);
  tracker.denied();
  tracker.step(14);
  tracker.position({ longitude: 127.2 });
  tracker.step(1);
  tracker.step(14);
  tracker.position({ longitude: 127.2002 });
  tracker.step(1);
  assert.deepEqual(points.map((point) => point.breakBefore ?? false), [false, true, true, false]);
  assert.deepEqual(routeSegments(points).filter(({ gap }) => gap).map(({ points }) =>
    points.map(({ longitude }) => longitude)), [[127, 127.1], [127.1, 127.2]]);
  assert.equal(pathDistance(points), pathDistance(points.slice(2)));
  assert.ok(pathDistance(points) > 0);
  stop();
});

test("#733-S3 새로고침 복원은 경계를 만들고 짧은 종료 실패 후 재개는 기존 경로를 잇는다", () => {
  const saved = { latitude: 37.5, longitude: 127, recordedAt: new Date(0).toISOString() };
  for (const [previousPoint, breakOnResume] of [[undefined, true], [saved, true], [saved, false]] as const) {
    const tracker = fakeTracking();
    const points: WalkPoint[] = [];
    const stop = observeWalk({ ...tracker, previousPoint, breakOnResume, onTick() {}, onLocation() {}, onPoint: (point) => points.push(point) });
    tracker.step(5);
    tracker.position({ longitude: 127.0002 });
    tracker.step(1);
    assert.equal(points.length, 1);
    assert.equal(points[0].breakBefore ?? false, Boolean(previousPoint && breakOnResume));
    if (previousPoint && !breakOnResume) assert.ok(pathDistance([previousPoint, ...points]) > 0);
    stop();
  }
});

test("#733-S4 위치 대기, 약한 신호, 기록 중, 권한 없음 상태를 구분한다", () => {
  const tracker = fakeTracking();
  const states: string[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation: (state) => states.push(state), onPoint() {} });
  tracker.position({ accuracy: 50 });
  tracker.step(1);
  tracker.position();
  tracker.step(1);
  tracker.step(16);
  tracker.denied();
  assert.deepEqual(states, ["waiting", "weak", "ok", "weak", "denied"]);
  stop();
});

test("#733-S4 실제 화면 잠금 획득·해제와 화면 복귀를 상태에 반영한다", async () => {
  const page = Object.assign(new EventTarget(), { visibilityState: "visible" as DocumentVisibilityState });
  class MockWakeLock extends EventTarget {
    released = false;
    type = "screen" as const;
    onrelease = null;
    async release() {
      this.released = true;
      this.dispatchEvent(new Event("release"));
    }
  }
  const first = Promise.withResolvers<WakeLockSentinel>();
  const second = Promise.withResolvers<WakeLockSentinel>();
  const requests = [first, second];
  const states: boolean[] = [];
  const stop = keepWalkScreenAwake(page, { request: () => requests.shift()!.promise }, (held) => states.push(held));
  assert.deepEqual(states, []);
  const lock = new MockWakeLock();
  first.resolve(lock);
  await first.promise;
  await new Promise(setImmediate);
  assert.equal(states.at(-1), true);
  page.visibilityState = "hidden";
  page.dispatchEvent(new Event("visibilitychange"));
  await lock.release();
  assert.equal(states.at(-1), false);
  page.visibilityState = "visible";
  page.dispatchEvent(new Event("visibilitychange"));
  const renewed = new MockWakeLock();
  second.resolve(renewed);
  await second.promise;
  assert.equal(states.at(-1), true);
  stop();
  assert.equal(states.at(-1), false);
  assert.equal(renewed.released, true);
});

test("#636-S2 위치 권한을 잃으면 마지막 위치를 다시 기록하지 않고 종료하면 감시와 타이머를 정리한다", () => {
  const tracker = fakeTracking();
  const locations: string[] = [];
  const points: WalkPoint[] = [];
  const stop = observeWalk({ ...tracker, onTick() {}, onLocation: (state) => locations.push(state), onPoint: (point) => points.push(point) });
  tracker.position();
  tracker.step(1);
  tracker.denied();
  tracker.step(15);
  stop();
  tracker.position();
  tracker.step(15);
  assert.deepEqual(locations, ["waiting", "ok", "denied"]);
  assert.equal(points.length, 1);
  assert.deepEqual(tracker.snapshot(), { registrations: 1, cleaned: [1], timerStops: 1 });
});

test("#636-S5 계정별 산책 요청과 늦은 응답은 다른 계정의 복원 정보를 바꾸지 않는다", async () => {
  for (const revoked of [true, false]) {
    const started = Promise.withResolvers<Walk>();
    const ended = Promise.withResolvers<WalkEnd>();
    const endRequested = Promise.withResolvers<void>();
    const records = new Map<string, ActiveWalk>();
    const key = (owner: string, petId: string) => JSON.stringify([owner, petId]);
    const walks = createWalkSession({
      start: () => started.promise,
      async addPoints() {},
      end() {
        endRequested.resolve();
        return ended.promise;
      },
    }, {
      load: (owner, petId) => records.get(key(owner, petId)) ?? null,
      save: (owner, active) => { records.set(key(owner, active.walk.petId), active); },
      clear: (owner, petId) => { records.delete(key(owner, petId)); },
    });

    const first = walks.start("A", "10");
    const second = walks.start("B", "10");
    if (revoked) walks.revokeAccess("A", "10");
    started.resolve({ walkId: "11", petId: "10", startedAt: "2026-12-05T01:00:00Z" });
    await first;
    const { walk, recorder } = await second;
    assert.equal(walks.resume("A", "10")?.walk.walkId, revoked ? undefined : "11");
    assert.equal(walks.resume("B", "10")?.walk.walkId, "11");

    const ending = walks.end("B", walk, recorder, { flush: false });
    await endRequested.promise;
    if (revoked) {
      walks.revokeAccess("B", "10");
      records.set(key("B", "10"), { walk: { ...walk, walkId: "12" }, points: [], sentCount: 0 });
    }
    ended.resolve({ status: "ENDED", endedAt: "2026-12-05T01:05:00Z" });
    await ending;
    assert.equal(walks.resume("B", "10")?.walk.walkId, revoked ? "12" : undefined);
    assert.equal(walks.resume("A", "10")?.walk.walkId, revoked ? undefined : "11");
  }
});
