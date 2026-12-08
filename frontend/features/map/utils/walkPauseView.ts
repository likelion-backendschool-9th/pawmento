// 일시정지·산책 재개 버튼과 화면 안내를 고른다 (#1007-R5, R7). 서버 확인을 기다리는 동안 문구가 번쩍이지 않게 한다.

// 서버 확인이 이보다 오래 걸릴 때만 누른 버튼에 "확인 중…"을 보인다
export const PAUSE_BUSY_LABEL_DELAY_MS = 400;

type PauseLabelState = { pauseBusy: boolean; slow: boolean; pauseRecovery: boolean; paused: boolean };

export function pauseButtonLabel({ pauseBusy, slow, pauseRecovery, paused }: PauseLabelState) {
  if (pauseBusy && slow) return "확인 중…";
  if (pauseRecovery && !pauseBusy) return "상태 다시 확인";
  return paused ? "산책 재개" : "일시정지";
}

type AwakeState = { walking: boolean; paused: boolean; pauseRecovery: boolean };

// 화면 꺼짐 방지를 잡아 둘지. 일시정지를 보내는 동안(pauseBusy)에도 풀지 않는다. 확인된 일시정지에서만 푼다 (#1007-S11)
export function keepsScreenAwake({ walking, paused, pauseRecovery }: AwakeState) {
  return walking && !paused && !pauseRecovery;
}

type NoteState = { walking: boolean; paused: boolean; pauseBusy: boolean; stopped: boolean; screenAwake: boolean };

// "경로를 기록하려면 화면을 켜 두어 주세요."를 보일지. 전환 중에는 보이지 않는다 (#1007-S10, S11)
export function showsScreenNote({ walking, paused, pauseBusy, stopped, screenAwake }: NoteState) {
  return walking && !paused && !pauseBusy && !stopped && !screenAwake;
}

// 산책 종료를 누를 때 확인 창을 띄울지. 서버가 이미 닫은 산책은 바로 끝낸다 (#1007-S15, S16)
export function asksBeforeEnding({ closed }: { closed: boolean }) {
  return !closed;
}
