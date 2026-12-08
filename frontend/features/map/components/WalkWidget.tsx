"use client";
import { useEffect, useRef, useState, type Ref } from "react";
import { activityIconPaths, activityLabels, type WalkActivity, type WalkActivityKind } from "../utils/walkActivities";
import { formatDistance, formatDuration, pathDistance } from "../utils/walk";
import type { useWalkSession } from "../hooks/useWalkSession";
import { WalkLocationConsentSheet } from "./WalkLocationConsentSheet";
import { WalkEndConfirm } from "./WalkEndConfirm";
import { prepareWalkPhoto } from "../hooks/prepareWalkPhoto";
import { walkPhotoProblem, WALK_PHOTO_ACCEPT } from "../utils/walkPhoto";
import { asksBeforeEnding, pauseButtonLabel, PAUSE_BUSY_LABEL_DELAY_MS, showsScreenNote } from "../utils/walkPauseView";
import styles from "./WalkWidget.module.css";

type Props = { session: ReturnType<typeof useWalkSession>; actionRef?: Ref<HTMLButtonElement>; photoCount: number; addActivity: (activity: WalkActivity) => Promise<"server" | "local" | "failed" | "consent"> };

export function WalkWidget({ session, actionRef, photoCount, addActivity }: Props) {
  const { phase, location, closed, points, seconds, error, unsent, outcome, paused, pauseBusy, pauseRecovery } = session;
  const active = phase === "walking" || phase === "ending";
  const moving = !paused && !pauseBusy && phase === "walking" && location === "ok" && !closed && !session.atLimit;
  // 위치 권한이 꺼졌거나 위치를 쓸 수 없거나 서버가 닫은 산책은 기록이 멈춘 상태다
  const stopped = closed || session.atLimit || location === "denied" || location === "unsupported";
  const status = phase === "ended" ? "산책을 마쳤어요"
    : !active ? "산책을 떠나 볼까요?"
    : closed || session.atLimit ? "기록이 멈췄어요"
    : paused ? "일시정지 중"
    : location === "denied" ? "위치 권한이 꺼져 있어요"
    : location === "unsupported" ? "위치를 사용할 수 없어요"
    : location === "ok" ? "위치 기록 중"
    : location === "weak" ? "GPS 신호가 약해요"
    : "위치를 기다리고 있어요";
  const distance = formatDistance(pathDistance(points));
  const picker = useRef<HTMLInputElement>(null);
  const photoCapture = useRef<{ point: WalkActivity["point"]; recordedAt: string } | null>(null);
  const [feedback, setFeedback] = useState("");
  const recording = useRef(false);
  const [savingActivity, setSavingActivity] = useState(false);
  const canRecord = moving && points.length > 0 && !savingActivity;
  // 서버 확인이 금방 끝나면 버튼 글자를 바꾸지 않는다. 오래 걸릴 때만 "확인 중…"을 보인다 (#1007-S10)
  const [slowPause, setSlowPause] = useState(false);
  useEffect(() => {
    if (!pauseBusy) return;
    const timer = setTimeout(() => setSlowPause(true), PAUSE_BUSY_LABEL_DELAY_MS);
    return () => { clearTimeout(timer); setSlowPause(false); };
  }, [pauseBusy]);
  const [confirmingEnd, setConfirmingEnd] = useState(false);

  async function record(kind: WalkActivityKind, point: WalkActivity["point"] | undefined = points.at(-1), photo?: string, recordedAt = new Date().toISOString()) {
    if (!point || recording.current) return;
    recording.current = true;
    setSavingActivity(true);
    try {
      const saved = await addActivity({ kind, point: { latitude: point.latitude, longitude: point.longitude }, recordedAt, photo });
      if (saved === "consent") {
        session.requestLocationConsent();
        setFeedback("동의한 뒤 활동을 다시 남겨 주세요.");
        return;
      }
      setFeedback(saved === "failed"
        ? "기록을 모두 저장하지 못했어요."
        : saved === "server"
          ? `${activityLabels[kind]} 기록을 저장했어요.`
          : `${activityLabels[kind]} 기록을 이 브라우저에 저장했어요.`);
    } catch {
      setFeedback("기록을 저장하지 못했어요. 다시 시도해 주세요.");
    } finally {
      recording.current = false;
      setSavingActivity(false);
    }
  }
  return (
    <section className={styles.widget} data-active={active} aria-label="산책 위젯">
      {!active && <div className={styles.prepareHeading}>
        <div>
          <h1>산책 준비</h1>
        </div>

      </div>}
      {active && <div className={styles.summary}>
        <div className={styles.metrics}>
          <p className={styles.status} data-compact={moving || paused} role="status"><i data-active={moving} aria-hidden="true" />{status}</p>
          <dl data-long={seconds >= 3600}>
            <div><dt>거리</dt><dd>{distance.value}<small>{distance.unit}</small></dd></div>
            <div><dt>시간 {moving && <span className={styles.recording}>● 기록 중</span>}{paused && <span className={styles.recording}>일시정지</span>}</dt><dd>{formatDuration(seconds).replace(/^00:/, "")}</dd></div>
          </dl>
        </div>
      </div>}
      {active && <div className={styles.events} aria-label="산책 활동">
        <button type="button" disabled={!canRecord} onClick={() => {
          const point = points.at(-1);
          photoCapture.current = point ? { point, recordedAt: new Date().toISOString() } : null;
          picker.current?.click();
        }} data-kind="photo">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d={activityIconPaths.photo} /></svg>
          사진 남기기 {photoCount > 0 && <small>· {photoCount}장</small>}
        </button>
      </div>}
      {active && <input ref={picker} type="file" accept={WALK_PHOTO_ACCEPT} hidden onChange={(event) => {
        const file = event.currentTarget.files?.[0];
        const capture = photoCapture.current;
        const input = event.currentTarget;
        input.value = "";
        photoCapture.current = null;
        if (!file || !capture) return;
        // 카메라·사진첩의 큰 사진도 받아 보내기 전에 줄인다 (#1007-S12, S13)
        const problem = walkPhotoProblem(file);
        if (problem) { setFeedback(problem); return; }
        void prepareWalkPhoto(file).then(
          (photo) => record("photo", capture.point, photo, capture.recordedAt),
          (cause: unknown) => setFeedback(cause instanceof Error ? cause.message : "사진을 읽지 못했어요. 다른 사진을 선택해 주세요."),
        );
      }} />}
      {active && feedback && <p className={styles.feedback} role="status">{feedback}</p>}
      <div className={styles.controls} data-active={active}>
        {active && !closed && <button type="button" className={styles.pause}
          disabled={savingActivity || pauseBusy || phase === "ending" || session.consentNeeded}
          data-quiet={pauseBusy && !slowPause}
          onClick={() => void session.changePause()}>
          <span aria-hidden="true" className={paused ? styles.playIcon : styles.pauseIcon} />{pauseButtonLabel({ pauseBusy, slow: slowPause, pauseRecovery, paused })}
        </button>}
        <button ref={actionRef} type="button" className={styles.action} disabled={savingActivity || pauseBusy || pauseRecovery || phase === "checking" || phase === "starting" || phase === "ending"} data-quiet={pauseBusy}
        onClick={() => { if (!active) void session.start(); else if (asksBeforeEnding({ closed })) setConfirmingEnd(true); else void session.finish(); }}>
        {active && <span aria-hidden="true" className={styles.stopIcon} />}
        {phase === "checking" ? "산책 확인 중…" : phase === "starting" ? "시작하는 중…" : phase === "ending" ? "끝내는 중…" : active ? "산책 종료" : "산책 시작"}
      </button>
      </div>
      {confirmingEnd && active && <WalkEndConfirm onContinue={() => setConfirmingEnd(false)} onEnd={() => { setConfirmingEnd(false); void session.finish(); }} />}
      {session.restoreFailed && <div className={styles.warning} role="alert">
        <p>산책 상태를 불러오지 못했어요.</p>
        <button className="button secondary" type="button" onClick={session.retryRestore}>다시 불러오기</button>
      </div>}
      {active && session.atLimit && <p className={styles.warning} role="status">기록할 수 있는 좌표 한도에 도달했어요.</p>}
      {/* 화면 꺼짐 방지를 못 얻은 기기에서는 화면이 꺼지면 길이 기록되지 않는다 */}
      {showsScreenNote({ walking: phase === "walking", paused, pauseBusy, stopped, screenAwake: session.screenAwake }) && <p className={styles.note}>경로를 기록하려면 화면을 켜 두어 주세요.</p>}
      {active && (location === "denied" || location === "unsupported" || closed) && <p className={styles.warning} role="alert">{closed ? "서버가 산책을 닫았어요. 끝내기를 눌러 마무리해 주세요." : location === "denied" ? "위치 권한을 허용해야 길을 기록할 수 있어요." : "이 브라우저에서는 위치를 기록할 수 없어요."}</p>}
      {unsent && !closed && <p className={styles.warning} role="status">최근에 걸은 길을 아직 저장하지 못했어요. 기록을 잃지 않도록 이 화면을 새로고침하거나 탭을 닫지 말아 주세요.</p>}
      {phase === "ended" && (outcome?.status === "INTERRUPTED" || outcome?.complete === false) && <p className={styles.warning}>서버에 도착한 길만 저장됐어요.</p>}
      {error && <p className={styles.warning} role="alert">{error}</p>}
      {error && active && <button className={styles.discard} type="button" onClick={() => void session.finish({ flush: false })}>저장하지 못한 길은 버리고 끝내기</button>}
      {session.consentNeeded && (
        <WalkLocationConsentSheet
          walking={active}
          busy={session.consentBusy}
          error={session.consentError}
          onAgree={() => void session.agreeLocationConsent()}
          onDismiss={session.dismissLocationConsent}
        />
      )}
    </section>
  );
}
