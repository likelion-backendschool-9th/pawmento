import assert from "node:assert/strict";
import test from "node:test";
import { walkReturnBar } from "../features/map/utils/walkReturnBar.ts";

const active = { pet: { id: "10", name: "보리" }, phase: "walking", closed: false, points: [], seconds: 1458 };

test("#636-S3 다른 아이의 다이어리에서도 산책 중인 아이의 거리와 시간으로 복귀할 수 있다", () => {
  const path = "/pets/11/diary";
  assert.deepEqual(walkReturnBar(path, active), {
    href: "/pets/10/map/walk",
    status: "recording",
    name: "보리",
    distance: "0m",
    duration: "24:18",
  });
  assert.equal(walkReturnBar(path, { ...active, seconds: active.seconds + 1 })?.duration, "24:19");
  assert.equal(walkReturnBar("/pets/10/map/walk", active), null);
  assert.equal(walkReturnBar("/pets/10/map/walk", { ...active, outingVisible: false })?.href, "/pets/10/map/walk");
  assert.equal(walkReturnBar(path, { ...active, points: [
    { latitude: 37, longitude: 127, recordedAt: "2026-12-05T10:00:00Z" },
    { latitude: 37.01, longitude: 127, recordedAt: "2026-12-05T10:10:00Z" },
  ] })?.distance, "1.11km");
  assert.equal(walkReturnBar("/pets/10/map", { ...active, outingVisible: true }), null);
});

test("#636-S4 종료 응답을 기다릴 때에는 표시하고 종료한 뒤에는 숨긴다", () => {
  assert.equal(walkReturnBar("/home", null), null);
  for (const phase of ["checking", "idle", "starting", "ended"]) {
    assert.equal(walkReturnBar("/home", { ...active, phase }), null);
  }
  assert.equal(walkReturnBar("/home", { ...active, phase: "ending" })?.href, "/pets/10/map/walk");
});

test("#636-S4 서버가 기록을 닫으면 시간 대신 마무리할 산책을 표시한다", () => {
  const closed = { ...active, closed: true };
  const expected = { href: "/pets/10/map/walk", name: "보리", status: "closed" };
  assert.deepEqual(walkReturnBar("/home", closed), expected);
  assert.deepEqual(walkReturnBar("/home", { ...closed, seconds: closed.seconds + 1 }), expected);
  assert.equal(walkReturnBar("/pets/10/map/walk", closed), null);
  assert.equal(walkReturnBar("/home", { ...closed, phase: "ended" }), null);
});
