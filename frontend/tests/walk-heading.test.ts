import assert from "node:assert/strict";
import test from "node:test";
import { headingChanged, pickHeading, sensorHeading, travelHeading } from "../features/map/utils/walkHeading.ts";

test("#1007-S7 센서, 진행 방향, 없음 순서로 고른다", () => {
  assert.equal(pickHeading(30, 90), 30);
  assert.equal(pickHeading(null, 90), 90);
  assert.equal(pickHeading(null, null), null);
});

test("#1007-S7 센서 값을 0~360으로 맞추고 화면 방향만큼 보정한다", () => {
  assert.equal(sensorHeading({ webkitCompassHeading: 350 }, 90), 80);
  assert.equal(sensorHeading({ alpha: 90, absolute: true }), 270);
  assert.equal(sensorHeading({ alpha: 0, absolute: true }), 0);
  // 절대 방향이 아닌 alpha는 북쪽을 알 수 없어 쓰지 않는다
  assert.equal(sensorHeading({ alpha: 90, absolute: false }), null);
});

test("#1007-S7 마지막 두 점으로 진행 방향을 구하고, 너무 가까우면 없음이다", () => {
  const start = { latitude: 37.5, longitude: 127 };
  const east = travelHeading([start, { latitude: 37.5, longitude: 127.001 }]);
  assert.ok(east !== null && Math.abs(east - 90) < 1);
  const north = travelHeading([start, { latitude: 37.501, longitude: 127 }]);
  assert.ok(north !== null && (north < 1 || north > 359));
  assert.equal(travelHeading([start, { latitude: 37.50001, longitude: 127 }]), null);
  // 서 있는 동안 받은 가까운 점은 건너뛰어 마지막 방향을 그대로 둔다
  const stood = travelHeading([start, { latitude: 37.5, longitude: 127.001 }, { latitude: 37.50001, longitude: 127.001 }]);
  assert.ok(stood !== null && Math.abs(stood - 90) < 5);
});

test("#1007-S7 3° 미만의 떨림은 다시 그리지 않는다", () => {
  assert.equal(headingChanged(10, 12), false);
  assert.equal(headingChanged(10, 13), true);
  assert.equal(headingChanged(359, 1), false);
  assert.equal(headingChanged(null, 10), true);
  assert.equal(headingChanged(10, null), true);
});

test("#1007-S6 일시정지 뒤 재개한 첫 점은 멈춘 동안 옮긴 방향을 쓰지 않는다", () => {
  const start = { latitude: 37.5, longitude: 127 };
  // 북쪽으로 걷다가 멈추고, 멈춘 동안 동쪽으로 옮긴 뒤 재개했다
  const walked = { latitude: 37.501, longitude: 127 };
  const resumed = { latitude: 37.501, longitude: 127.001, breakBefore: true };
  assert.equal(travelHeading([start, walked, resumed]), null);
  // 재개한 뒤 걸으면 그 구간의 방향을 쓴다
  const after = travelHeading([start, walked, resumed, { latitude: 37.501, longitude: 127.002 }]);
  assert.ok(after !== null && Math.abs(after - 90) < 1);
});
