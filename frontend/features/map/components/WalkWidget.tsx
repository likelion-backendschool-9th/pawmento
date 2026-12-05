"use client";
import type { Ref } from "react";
import { formatDistance, formatDuration, pathDistance } from "../utils/walk";
import type { useWalkSession } from "../hooks/useWalkSession";
import { WalkLocationConsentSheet } from "./WalkLocationConsentSheet";
import styles from "./WalkWidget.module.css";

type Props = { session: ReturnType<typeof useWalkSession>; actionRef?: Ref<HTMLButtonElement> };

export function WalkWidget({ session, actionRef }: Props) {
  const { phase, location, closed, points, seconds, error, unsent, outcome } = session;
  const active = phase === "walking" || phase === "ending";
  const moving = phase === "walking" && location === "ok" && !closed && !session.atLimit;
  // 위치 권한이 꺼졌거나 위치를 쓸 수 없거나 서버가 닫은 산책은 기록이 멈춘 상태다
  const stopped = closed || session.atLimit || location === "denied" || location === "unsupported";
  const status = phase === "ended" ? "산책을 마쳤어요"
    : !active ? "산책을 떠나 볼까요?"
    : closed || session.atLimit ? "기록이 멈췄어요"
    : location === "denied" ? "위치 권한이 꺼져 있어요"
    : location === "unsupported" ? "위치를 사용할 수 없어요"
    : location === "ok" ? "위치 기록 중"
    : location === "weak" ? "GPS 신호가 약해요"
    : "위치를 기다리고 있어요";
  const distance = formatDistance(pathDistance(points));
  return (
    <section className={styles.widget} aria-label="산책 위젯">
      <div className={styles.summary}>
        <div className={styles.scene} data-moving={moving} aria-label={moving ? "걷는 강아지" : "쉬는 강아지"} role="img">
          <span className={styles.sprite} aria-hidden="true" />
        </div>
        <div className={styles.metrics}>
          <p className={styles.status} role="status"><i data-active={moving} aria-hidden="true" />{status}</p>
          <dl>
            <div><dt>걸은 거리</dt><dd>{distance.value}<small>{distance.unit}</small></dd></div>
            <div><dt>산책 시간</dt><dd>{formatDuration(seconds)}</dd></div>
          </dl>
        </div>
      </div>
      <button ref={actionRef} type="button" className={styles.action} disabled={phase === "checking" || phase === "starting" || phase === "ending"} onClick={() => void (active ? session.finish() : session.start())}>
        <span aria-hidden="true">{active ? "□" : "↗"}</span>
        {phase === "checking" ? "산책 확인 중…" : phase === "starting" ? "시작하는 중…" : phase === "ending" ? "끝내는 중…" : active ? "산책 끝내기" : "산책 시작"}
      </button>
      {session.restoreFailed && <div className={styles.warning} role="alert">
        <p>산책 상태를 불러오지 못했어요.</p>
        <button className="button secondary" type="button" onClick={session.retryRestore}>다시 불러오기</button>
      </div>}
      {active && session.atLimit && <p className={styles.warning} role="status">기록할 수 있는 좌표 한도에 도달했어요.</p>}
      {session.pendingCount > 0 && !unsent && !closed && <p className={styles.note}>
        방금 걸은 길을 모아 저장하고 있어요. 새로고침하거나 탭을 닫으면 최근 기록이 사라질 수 있어요.
      </p>}
      {phase === "walking" && !stopped && <p className={styles.note}>{session.screenAwake ? "화면 켜짐 유지 중" : "경로를 기록하려면 화면을 켜 두어 주세요."}</p>}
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
