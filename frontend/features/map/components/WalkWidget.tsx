"use client";
import Link from "next/link";
import { Icon } from "@/components/Icon";
import type { useWalkPreview } from "../hooks/useWalkPreview";
import { useRef, useState, type Ref } from "react";
import { activityIconPaths, activityLabels, type WalkActivity, type WalkActivityKind } from "../utils/walkActivities";
import { formatDistance, formatDuration, pathDistance } from "../utils/walk";
import type { useWalkSession } from "../hooks/useWalkSession";
import { WalkLocationConsentSheet } from "./WalkLocationConsentSheet";
import styles from "./WalkWidget.module.css";

type Props = { session: ReturnType<typeof useWalkSession>; actionRef?: Ref<HTMLButtonElement>; preview: ReturnType<typeof useWalkPreview>; historyHref: string; addActivity: (activity: WalkActivity) => Promise<"server" | "local" | "failed" | "consent"> };

export function WalkWidget({ session, actionRef, preview, historyHref, addActivity }: Props) {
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
        {preview.fix && <span aria-label="위치 확인됨"><i aria-hidden="true">✓</i>위치 확인됨</span>}
      </div>}
      {active && <div className={styles.summary}>
        <div className={styles.metrics}>
          <p className={styles.status} data-compact={moving || paused} role="status"><i data-active={moving} aria-hidden="true" />{status}</p>
          <dl>
            <div><dt>걸은 거리</dt><dd>{distance.value}<small>{distance.unit}</small></dd></div>
            <div><dt>산책 시간</dt><dd>{formatDuration(seconds)}</dd></div>
          </dl>
        </div>
      </div>}
      {active && <div className={styles.events} aria-label="산책 활동">
        <button type="button" disabled={!canRecord} onClick={() => record("stool")} data-kind="stool">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d={activityIconPaths.stool} /></svg>
          배변
        </button>
        <button type="button" disabled={!canRecord} onClick={() => record("urine")} data-kind="urine">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d={activityIconPaths.urine} /></svg>
          소변
        </button>
        <button type="button" disabled={!canRecord} onClick={() => {
          const point = points.at(-1);
          photoCapture.current = point ? { point, recordedAt: new Date().toISOString() } : null;
          picker.current?.click();
        }} data-kind="photo">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d={activityIconPaths.photo} /></svg>
          사진
        </button>
      </div>}
      {active && <input ref={picker} type="file" accept="image/jpeg,image/png" hidden onChange={(event) => {
        const file = event.currentTarget.files?.[0];
        const capture = photoCapture.current;
        const input = event.currentTarget;
        input.value = "";
        photoCapture.current = null;
        if (!file || !capture) return;
        if (!["image/jpeg", "image/png"].includes(file.type) || file.size > 2 * 1024 * 1024) {
          setFeedback("2MB 이하의 JPG 또는 PNG 사진을 선택해 주세요.");
          return;
        }
        const reader = new FileReader();
        reader.onload = () => { if (typeof reader.result === "string") record("photo", capture.point, reader.result, capture.recordedAt); };
        reader.onerror = () => setFeedback("사진을 읽지 못했어요. 다시 선택해 주세요.");
        reader.readAsDataURL(file);
      }} />}
      {active && feedback && <p className={styles.note} role="status">{feedback}</p>}
      <div className={styles.controls} data-active={active}>
        {active && !closed && <button type="button" className={styles.pause}
          disabled={savingActivity || pauseBusy || phase === "ending" || session.consentNeeded}
          onClick={() => void session.changePause()}>
          <span aria-hidden="true" className={paused ? styles.playIcon : styles.pauseIcon} />{pauseBusy ? "확인 중…" : pauseRecovery ? "상태 다시 확인" : paused ? "계속 걷기" : "일시정지"}
        </button>}
        <button ref={actionRef} type="button" className={styles.action} disabled={savingActivity || pauseBusy || pauseRecovery || phase === "checking" || phase === "starting" || phase === "ending"} onClick={() => void (active ? session.finish() : session.start())}>
        {active && <span aria-hidden="true" className={styles.stopIcon} />}
        {phase === "checking" ? "산책 확인 중…" : phase === "starting" ? "시작하는 중…" : phase === "ending" ? "끝내는 중…" : active ? "산책 종료" : "산책 시작"}
      </button>
      </div>
      {!active && <Link className={styles.historyLink} href={historyHref}>
        <Icon name="calendar" size={18} />산책 기록<Icon name="chevron" size={16} />
      </Link>}
      {session.restoreFailed && <div className={styles.warning} role="alert">
        <p>산책 상태를 불러오지 못했어요.</p>
        <button className="button secondary" type="button" onClick={session.retryRestore}>다시 불러오기</button>
      </div>}
      {active && session.atLimit && <p className={styles.warning} role="status">기록할 수 있는 좌표 한도에 도달했어요.</p>}
      {session.pendingCount > 0 && !unsent && !closed && <p className={styles.note}>
        방금 걸은 길을 모아 저장하고 있어요. 새로고침하거나 탭을 닫으면 최근 기록이 사라질 수 있어요.
      </p>}
      {phase === "walking" && !paused && !stopped && <p className={styles.note}>{session.screenAwake ? "화면 켜짐 유지 중" : "경로를 기록하려면 화면을 켜 두어 주세요."}</p>}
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
