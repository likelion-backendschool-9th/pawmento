import assert from "node:assert/strict";
import test from "node:test";
import { asksBeforeEnding, keepsScreenAwake, pauseButtonLabel, showsScreenNote } from "../features/map/utils/walkPauseView.ts";

test("#1007-S11 일시정지를 보내는 동안 화면 꺼짐 방지를 유지하고 안내 문구와 '확인 중…'을 늦게만 보인다", () => {
  assert.equal(keepsScreenAwake({ walking: true, paused: false, pauseRecovery: false }), true, "보내는 중에도 유지");
  assert.equal(keepsScreenAwake({ walking: true, paused: true, pauseRecovery: false }), false, "확인된 일시정지에서는 푼다");
  const note = { walking: true, paused: false, pauseBusy: false, stopped: false, screenAwake: false };
  assert.equal(showsScreenNote(note), true);
  assert.equal(showsScreenNote({ ...note, pauseBusy: true }), false, "전환 중에는 문구 없음");
  assert.equal(showsScreenNote({ ...note, paused: true }), false);
  assert.equal(pauseButtonLabel({ pauseBusy: true, slow: false, pauseRecovery: false, paused: false }), "일시정지");
  assert.equal(pauseButtonLabel({ pauseBusy: true, slow: true, pauseRecovery: false, paused: false }), "확인 중…");
});

test("#1007-S14 일시정지 중에는 왼쪽 버튼이 '산책 재개'다", () => {
  assert.equal(pauseButtonLabel({ pauseBusy: false, slow: false, pauseRecovery: false, paused: true }), "산책 재개");
  assert.equal(pauseButtonLabel({ pauseBusy: false, slow: false, pauseRecovery: true, paused: true }), "상태 다시 확인");
});

test("#1007-S16 서버가 이미 닫은 산책은 확인 창 없이 끝낸다", () => {
  assert.equal(asksBeforeEnding({ closed: false }), true);
  assert.equal(asksBeforeEnding({ closed: true }), false);
});
