"use client";
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import type { Walk, WalkOutcome, WalkPauseState, WalkPoint } from "@/features/map/types/Walk";
import { walkSeconds } from "../utils/walkRecord";
import { keepWalkScreenAwake } from "../utils/keepWalkScreenAwake";
import { keepsScreenAwake } from "../utils/walkPauseView";
import { observeWalk } from "../utils/observeWalk";
import type { WalkRecorder } from "@/features/map/utils/WalkRecorder";
import {
  elapsedSeconds,
  FLUSH_EVERY_POINTS,
  MAX_POINTS_PER_WALK,
  isServerPetId,
} from "@/features/map/utils/walk";

export type WalkPhase = "checking" | "idle" | "starting" | "walking" | "ending" | "ended";
type CompletedWalk = { walk: Walk; points: WalkPoint[]; outcome: WalkOutcome };

export type LocationState = "waiting" | "weak" | "ok" | "denied" | "unsupported";

// 산책 한 번의 흐름(시작 → 위치 모으기 → 서버로 보내기 → 끝내기)을 화면에 이어 주는 훅이다.
export function useWalkSession(petId: string | null, owner: string | null, enabled: boolean) {
  const { dependencies, account, reloadAccount } = useApp();
  const walks = dependencies.walk;
  const [phase, setPhase] = useState<WalkPhase>("checking");
  const [walk, setWalk] = useState<Walk | null>(null);
  const [points, setPoints] = useState<WalkPoint[]>([]);
  const [now, setNow] = useState(() => Date.now());
  const [screenAwake, setScreenAwake] = useState(false);
  const [location, setLocation] = useState<LocationState>("waiting");
  const [error, setError] = useState("");
  const [unsent, setUnsent] = useState(false); // 서버로 못 보낸 좌표가 있다
  const [closed, setClosed] = useState(false); // 서버가 이미 닫은 산책이다(이후 좌표는 기록하지 않는다)
  const [completed, setCompleted] = useState<Record<string, CompletedWalk>>({});
  const [outcome, setOutcome] = useState<WalkOutcome | null>(null);
  // 위치정보 이용약관 동의가 필요해 시트를 띄운다 (#506-S15)
  const [consentNeeded, setConsentNeeded] = useState(false);
  const [consentBusy, setConsentBusy] = useState(false);
  const [consentError, setConsentError] = useState("");
  const operation = useRef(false);
  const [clockOffset, setClockOffset] = useState(0);
  const [pauseBusy, setPauseBusy] = useState(false);
  const [pauseRecovery, setPauseRecovery] = useState(false);
  const paused = walk?.pauseState?.paused === true;
  const revision = useRef(0);
  const recorder = useRef<WalkRecorder | null>(null);
  const breakOnResume = useRef(false);
  const [restoreFailure, setRestoreFailure] = useState<string | null>(null);
  const [restoreAttempt, setRestoreAttempt] = useState(0);
  const [pendingCount, setPendingCount] = useState(0);
  const [loadedPet, setLoadedPet] = useState<string | null>(null);
  const access = useRef({ enabled, mounted: false });
  useLayoutEffect(() => {
    access.current = { enabled, mounted: true };
    return () => { access.current = { enabled: false, mounted: false }; };
  }, [enabled]);
  // 걷는 중에 동의 시트를 닫았다. 이 산책에서는 좌표 보내기가 403이어도 시트를 다시 띄우지 않는다 (#629 리뷰)
  const consentDismissed = useRef(false);

  const begin = useCallback((next: Walk, active: WalkRecorder) => {
    recorder.current = active;
    if (next.pauseState) active.observePauseVersion(next.pauseState.pauseVersion);
    breakOnResume.current = active.points.length > 0;
    setClockOffset(next.pauseState ? Date.parse(next.pauseState.serverTime) - Date.now() : 0);
    setPauseBusy(false);
    setPauseRecovery(false);
    setWalk(next);
    setPoints([...active.points]);
    setNow(Date.now());
    setPhase("walking");
  }, []);

  useEffect(() => {
    if (!owner || !petId || !enabled || loadedPet === petId) return;
    const abort = new AbortController();
    const current = revision.current;
    const isCurrent = () => !abort.signal.aborted && revision.current === current;
    void walks.restore(petId, walks.current, abort.signal).then((restored) => {
      if (!isCurrent()) return;
      recorder.current = null;
      setWalk(null);
      setPoints([]);
      setOutcome(null);
      setError("");
      setClosed(false);
      setUnsent(false);
      setPendingCount(0);
      setLocation("waiting");
      setConsentNeeded(false);
      setConsentBusy(false);
      setConsentError("");
      setRestoreFailure(null);
      setLoadedPet(petId);
      if (restored) begin(restored.walk, restored.recorder);
      else setPhase("idle");
    }).catch(() => {
      if (isCurrent()) setRestoreFailure(petId);
    });
    return () => abort.abort();
  }, [walks, owner, petId, begin, enabled, loadedPet, restoreAttempt]);

  const dismissResult = useCallback((id: string) => {
    setCompleted((current) => {
      if (!current[id]) return current;
      const next = { ...current };
      delete next[id];
      return next;
    });
  }, []);

  const revokePet = useCallback((id: string) => {
    dismissResult(id);
    if (owner) walks.revokeAccess(owner, id);
    if (id !== petId) return;
    revision.current++;
    operation.current = false;
    recorder.current = null;
    setLoadedPet(null);
    setRestoreFailure(null);
    setPendingCount(0);
    setPhase("checking");
    setWalk(null);
    setPoints([]);
    setOutcome(null);
    setConsentNeeded(false);
    setConsentBusy(false);
    setConsentError("");
  }, [dismissResult, owner, petId, walks]);

  const refreshPause = useCallback(async (active: WalkRecorder, currentWalk: Walk, recovering = false) => {
    const fresh = await walks.current(currentWalk.petId);
    if (recorder.current !== active || !access.current.enabled) return;
    if (!fresh || fresh.walk.walkId !== currentWalk.walkId || (recovering && !fresh.walk.pauseState)) {
      setClosed(true);
      setPauseRecovery(false);
      if (active.pendingCount === 0) setError("");
      return;
    }
    const state = fresh.walk.pauseState;
    if (!state) return;
    if (!await active.discardPausedPoints(state) || recorder.current !== active ||
        !access.current.enabled || !active.observePauseVersion(state.pauseVersion)) return;
    setPoints([...active.points]);
    setPendingCount(active.pendingCount);
    setUnsent(false);
    setClockOffset(Date.parse(state.serverTime) - Date.now());
    setNow(Date.now());
    setWalk((previous) => {
      if (!previous || previous.walkId !== currentWalk.walkId ||
          (previous.pauseState?.pauseVersion ?? -1) >= state.pauseVersion) return previous;
      return { ...previous, pauseState: state };
    });
    if (state.pauseVersion > (currentWalk.pauseState?.pauseVersion ?? 0)) {
      breakOnResume.current = active.points.length > 0;
    }
    setPauseRecovery(false);
    return state;
  }, [walks]);

  useEffect(() => {
    if (!paused || !walk || !enabled || closed || !isServerPetId(walk.petId)) return;
    const sync = () => {
      const active = recorder.current;
      if (active && !operation.current && document.visibilityState === "visible") {
        void refreshPause(active, walk).catch(() => {});
      }
    };
    const timer = setInterval(sync, 5000);
    document.addEventListener("visibilitychange", sync);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", sync);
    };
  }, [paused, walk, enabled, closed, refreshPause]);

  const send = useCallback(async () => {
    const active = recorder.current;
    if (!active || !access.current.enabled) return;
    try {
      await active.flush();
      if (recorder.current === active) {
        setPendingCount(active.pendingCount);
        setUnsent(false);
        if (walk && isServerPetId(walk.petId)) void refreshPause(active, walk).catch(() => {});
      }
    } catch (cause) {
      if (recorder.current !== active) return;
      setPendingCount(active.pendingCount);
      setUnsent(true);
      if (cause instanceof Error && "code" in cause && cause.code === "WALK_CLOSED") setClosed(true);
      if (cause instanceof Error && "code" in cause && cause.code === "WALK_PAUSED" && walk) {
        try { await refreshPause(active, walk); }
        catch { if (recorder.current === active) setPauseRecovery(true); }
      }
      // 걷는 중에 동의를 철회했거나 약관이 바뀌었다. 동의하면 남은 좌표를 다시 보낸다 (#506-S15)
      if (cause instanceof Error && "code" in cause && cause.code === "LOCATION_CONSENT_REQUIRED" && !consentDismissed.current) {
        setConsentNeeded(true);
      }
    }
  }, [walk, refreshPause]);

  useEffect(() => {
    if (phase !== "walking" || !enabled || !walk || !isServerPetId(walk.petId) || closed || consentNeeded) return;
    const onOnline = () => {
      const active = recorder.current;
      if (operation.current || !active || active.closed || active.pendingCount === 0) return;
      void send();
    };
    window.addEventListener("online", onOnline);
    return () => window.removeEventListener("online", onOnline);
  }, [phase, enabled, walk, closed, consentNeeded, send]);

  const atLimit = points.length >= MAX_POINTS_PER_WALK;
  const [locationAttempt, setLocationAttempt] = useState(0);
  const walking = phase === "walking" && enabled && !closed && !atLimit && !paused && !pauseBusy && !pauseRecovery;
  useEffect(() => {
    if (!walking || !walk || !owner) return;
    let denied = false;
    let disposed = false;
    let permission: PermissionStatus | undefined;
    const observe = () => observeWalk({
      geolocation: navigator.geolocation,
      previousPoint: recorder.current?.points.at(-1),
      breakOnResume: breakOnResume.current,
      now: Date.now,
      interval: (tick) => {
        const timer = setInterval(tick, 1000);
        return () => clearInterval(timer);
      },
      onLocation: (state) => {
        denied = state === "denied";
        if (denied && recorder.current?.points.length) breakOnResume.current = true;
        setLocation(state);
      },
      onTick: setNow,
      onPoint: (point) => {
        const active = recorder.current;
        if (operation.current || !access.current.enabled || !active?.record(point)) return;
        breakOnResume.current = false;
        setPoints([...active.points]);
        setPendingCount(active.pendingCount);
        if (active.pendingCount >= FLUSH_EVERY_POINTS) void send();
      },
    });
    let stop = observe();
    const retry = () => {
      if (!denied || disposed) return;
      stop();
      stop = observe();
    };
    const onPermissionChange = () => {
      if (permission?.state === "granted") retry();
    };
    const onVisible = () => {
      if (document.visibilityState === "visible" && permission?.state !== "denied") retry();
    };
    void navigator.permissions?.query({ name: "geolocation" }).then((status) => {
      if (disposed) return;
      permission = status;
      status.addEventListener("change", onPermissionChange);
    }).catch(() => {});
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      disposed = true;
      stop();
      permission?.removeEventListener("change", onPermissionChange);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [walking, walk, owner, walks, send, locationAttempt]);

  // 서버가 좌표 수신을 닫아도 사용자가 마무리할 때까지 경과 시간은 계속 표시한다.
  useEffect(() => {
    if (phase !== "walking" || !enabled || (!closed && !atLimit)) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [phase, enabled, closed, atLimit]);

  // 일시정지를 서버에 보내는 동안에도 화면 꺼짐 방지를 풀지 않는다. 풀었다 다시 잡으면 안내 문구가 번쩍인다 (#1007-S11)
  const awake = keepsScreenAwake({ walking: phase === "walking" && enabled && !closed && !atLimit, paused, pauseRecovery });
  useEffect(() => {
    if (awake) return keepWalkScreenAwake(document, navigator.wakeLock, setScreenAwake);
  }, [awake]);

  // 서버에 산책 시작을 보낸다. 서버가 위치정보 동의가 없다고 하면 시트를 띄운다 (#506-S15)
  const startWalk = useCallback(async () => {
    if (!owner || !petId || !access.current.enabled || loadedPet !== petId || operation.current) return;
    operation.current = true;
    // 새 산책에서는 다시 물어본다
    consentDismissed.current = false;
    setError("");
    setOutcome(null);
    dismissResult(petId);
    setPhase("starting");
    const current = revision.current;
    const isCurrent = () => access.current.mounted && revision.current === current;
    try {
      const started = await walks.start(owner, petId);
      if (!isCurrent()) return;
      setClosed(false);
      setUnsent(false);
      setPendingCount(0);
      setLocation("waiting");
      begin(started.walk, started.recorder);
    } catch (cause) {
      if (!isCurrent()) return;
      setPhase("idle");
      if (cause instanceof Error && "code" in cause && cause.code === "LOCATION_CONSENT_REQUIRED") {
        setConsentNeeded(true);
        return;
      }
      setError(cause instanceof Error ? cause.message : "산책을 시작하지 못했어요.");
    } finally {
      if (isCurrent()) operation.current = false;
    }
  }, [walks, owner, petId, begin, loadedPet, dismissResult]);

  // 산책 시작 버튼. 계정이 위치정보 동의가 필요하면 서버에 가지 않고 동의 시트부터 띄운다
  const start = useCallback(async () => {
    if (account?.locationConsentRequired) {
      setConsentNeeded(true);
      return;
    }
    await startWalk();
  }, [account, startWalk]);

  // 시트에서 동의하면 서버에 저장하고 계정을 다시 읽은 뒤 하던 일을 이어 간다.
  // 계정을 다시 읽는 동안 화면은 옛 계정을 보고 있어 start()가 아니라 startWalk()를 바로 부른다
  const agreeLocationConsent = useCallback(async () => {
    const current = revision.current;
    const isCurrent = () => access.current.enabled && revision.current === current;
    setConsentBusy(true);
    setConsentError("");
    try {
      await dependencies.member.agreeLocationConsent();
      // 세션을 다시 시작하면 이 화면이 다시 마운트돼 산책 상태를 잃는다. 계정만 다시 읽는다 (#629 리뷰)
      if (!isCurrent()) return;
      await reloadAccount();
      if (!isCurrent()) return;
      consentDismissed.current = false;
      setConsentNeeded(false);
      if (recorder.current && phase === "walking") void send();
      else await startWalk();
    } catch (cause) {
      if (isCurrent()) setConsentError(cause instanceof Error ? cause.message : "동의를 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    } finally {
      if (revision.current === current) setConsentBusy(false);
    }
  }, [dependencies.member, reloadAccount, phase, send, startWalk]);

  // 시트를 닫는다. 시작 전이면 산책을 하지 않고, 걷는 중이면 좌표는 보내지 못한 채 남는다
  const dismissLocationConsent = useCallback(() => {
    consentDismissed.current = true;
    setConsentNeeded(false);
    setConsentError("");
  }, []);

  const changePause = useCallback(async () => {
    const active = recorder.current;
    if (!walk || !active || phase !== "walking" || closed || consentNeeded || !access.current.enabled || operation.current) return;
    operation.current = true;
    setPauseBusy(true);
    setError("");
    const current = revision.current;
    const isCurrent = () => access.current.mounted && revision.current === current;
    const accept = (pauseState: WalkPauseState) => {
      if (!active.observePauseVersion(pauseState.pauseVersion)) return;
      setClockOffset(Date.parse(pauseState.serverTime) - Date.now());
      breakOnResume.current = active.points.length > 0;
      setNow(Date.now());
      setWalk({ ...walk, pauseState });
      setPauseRecovery(false);
    };
    try {
      if (!paused && !pauseRecovery) {
        try {
          await active.flush();
          if (!isCurrent()) return;
          setPendingCount(active.pendingCount);
          setUnsent(false);
        } catch (cause) {
          if (isCurrent() && cause instanceof Error && "code" in cause && cause.code === "WALK_PAUSED") {
            try { await refreshPause(active, walk); }
            catch { if (isCurrent()) setPauseRecovery(true); }
            return;
          }
          if (isCurrent()) {
            setPendingCount(active.pendingCount);
            setUnsent(true);
            setClosed(active.closed);
            setError("최근에 걸은 길을 보내지 못했어요. 일시정지를 다시 시도해 주세요.");
          }
          return;
        }
      }
      try {
        if (pauseRecovery) {
          await refreshPause(active, walk, true);
          return;
        }
        const next = await walks.setPaused(walk.walkId, !paused, walk.pauseState?.pauseVersion ?? 0);
        if (isCurrent()) accept(next);
      } catch {
        if (!isCurrent()) return;
        setPauseRecovery(true);
        setError("산책 상태를 확인하지 못했어요. 다시 확인해 주세요.");
        try {
          const state = await refreshPause(active, walk);
          if (isCurrent() && state?.paused === !paused) setError("");
        } catch {
          // 다음 시도에서도 서버 상태를 먼저 확인한다.
        }
      }
    } finally {
      if (isCurrent()) {
        operation.current = false;
        setPauseBusy(false);
      }
    }
  }, [walk, phase, closed, consentNeeded, paused, pauseRecovery, walks, refreshPause]);

  const finish = useCallback(
    async (options: { flush: boolean } = { flush: true }) => {
      if (!walk || !recorder.current || !owner || !access.current.enabled || operation.current) return;
      operation.current = true;
      setError("");
      setPhase("ending");
      const active = recorder.current;
      const current = revision.current;
      const isCurrent = () => access.current.mounted && revision.current === current;
      try {
        if (options.flush && isServerPetId(walk.petId) && active.points.length > 0) {
          await refreshPause(active, walk);
          if (!isCurrent()) return;
        }
        const result = await walks.end(owner, walk, active, options);
        if (!isCurrent()) return;
        setPendingCount(0);
        const resultPoints = result.status === "INTERRUPTED"
          ? active.points.slice(0, active.sentCount)
          : [...active.points];
        setPoints(resultPoints);
        setOutcome(result);
        setCompleted((previous) => ({ ...previous, [walk.petId]: { walk, points: resultPoints, outcome: result } }));
        setPhase("ended");
      } catch (cause) {
        if (!isCurrent()) return;
        setPendingCount(active.pendingCount);
        setUnsent(true);
        setError(
          cause instanceof Error ? cause.message : "산책을 끝내지 못했어요.",
        );
        setPhase("walking");
      } finally {
        if (isCurrent()) operation.current = false;
      }
    },
    [walk, owner, walks, refreshPause],
  );

  const warnUnsent = Boolean(enabled && petId && isServerPetId(petId) &&
    (phase === "walking" || phase === "ending") && pendingCount > 0);
  useEffect(() => {
    if (!warnUnsent) return;
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = true;
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [warnUnsent]);

  const supported = typeof navigator === "undefined" || "geolocation" in navigator;
  const currentTime = paused && walk?.pauseState?.pausedAt
    ? Date.parse(walk.pauseState.pausedAt)
    : now + clockOffset;
  const seconds = walk
    ? phase === "ended" && outcome
      ? walkSeconds({ ...walk, ...outcome, points })
      : Math.max(0, elapsedSeconds(walk.startedAt, currentTime) - (walk.pauseState?.pausedDurationSeconds ?? 0))
    : 0;
  return {
    phase: loadedPet === petId ? phase : "checking" as const,
    walk,
    points: loadedPet === petId ? points : [],
    restoreFailed: petId !== null && restoreFailure === petId,
    retryRestore: () => { setRestoreFailure(null); setRestoreAttempt((attempt) => attempt + 1); },
    pendingCount: warnUnsent ? pendingCount : 0,
    atLimit,
    seconds,
    paused,
    pauseBusy,
    pauseRecovery,
    changePause,
    retryLocation: () => { if (walking) setLocationAttempt((attempt) => attempt + 1); },
    screenAwake: awake && screenAwake,
    location: supported ? location : ("unsupported" as LocationState),
    error,
    unsent,
    closed,
    outcome,
    completed,
    dismissResult,
    revokePet,
    start,
    finish,
    consentNeeded,
    requestLocationConsent: () => { consentDismissed.current = false; setConsentNeeded(true); },
    consentBusy,
    consentError,
    agreeLocationConsent,
    dismissLocationConsent,
  };
}
