import assert from "node:assert/strict";
import test from "node:test";
import type { WalkRecord } from "../features/map/types/WalkRecord.ts";
import { walkRecordDialogView } from "../features/map/utils/walkRecordDialog.ts";

const walk = (status: WalkRecord["status"]): WalkRecord => ({
  walkId: "w1",
  // 한국 시각 12월 8일 오후 7:10 – 7:42
  startedAt: "2026-12-08T10:10:00Z",
  endedAt: status === "ENDED" ? "2026-12-08T10:42:00Z" : null,
  status,
  points: [{ latitude: 37.5, longitude: 127, recordedAt: "2026-12-08T10:42:00Z" }],
});

test("#1007-S19 끝난 산책은 공유·삭제를, 진행 중인 산책은 둘 다 숨긴다", () => {
  assert.deepEqual(
    (({ canShare, canDelete }) => ({ canShare, canDelete }))(walkRecordDialogView(walk("ENDED"), false)),
    { canShare: true, canDelete: true },
  );
  const live = walkRecordDialogView(walk("IN_PROGRESS"), false);
  assert.equal(live.canShare, false);
  assert.equal(live.canDelete, false);
});

test("#1007-S19 데모 계정의 예시 산책은 공유만 보인다", () => {
  const demo = walkRecordDialogView(walk("ENDED"), true);
  assert.equal(demo.canShare, true);
  assert.equal(demo.canDelete, false);
});

test("#1007-S19 제목 날짜·시간 범위·중단 표시를 고른다", () => {
  const ended = walkRecordDialogView(walk("ENDED"), false);
  assert.equal(ended.title, "12월 8일의 산책");
  assert.equal(ended.range, "오후 7:10 – 7:42");
  assert.equal(ended.interrupted, false);
  assert.equal(walkRecordDialogView(walk("INTERRUPTED"), false).interrupted, true);
});
