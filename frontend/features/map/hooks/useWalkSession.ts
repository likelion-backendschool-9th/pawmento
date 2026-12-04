"use client";
import { useCallback, useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import type { Walk, WalkOutcome, WalkPoint } from "@/features/map/types/Walk";
import { walkSeconds } from "../utils/walkRecord";
import type { WalkRecorder } from "@/features/map/utils/WalkRecorder";
import {
  elapsedSeconds,
  FLUSH_EVERY_POINTS,
  SAMPLE_INTERVAL_MS,
} from "@/features/map/utils/walk";

export type WalkPhase = "checking" | "idle" | "starting" | "walking" | "ending" | "ended";
export type LocationState = "waiting" | "ok" | "denied" | "unsupported";

// 산책 한 번의 흐름(시작 → 위치 모으기 → 서버로 보내기 → 끝내기)을 화면에 이어 주는 훅이다.
export function useWalkSession(petId: string) {
  const { dependencies, account, reloadAccount } = useApp();
  const walks = dependencies.walk;
  // 진행 중인 산책은 계정별로 따로 남긴다
  const owner = account?.id ?? null;
  const [phase, setPhase] = useState<WalkPhase>("checking");
  const [walk, setWalk] = useState<Walk | null>(null);
  const [points, setPoints] = useState<WalkPoint[]>([]);
  const [now, setNow] = useState(() => Date.now());
  const [location, setLocation] = useState<LocationState>("waiting");
  const [error, setError] = useState("");
  const [unsent, setUnsent] = useState(false); // 서버로 못 보낸 좌표가 있다
  const [closed, setClosed] = useState(false); // 서버가 이미 닫은 산책이다(이후 좌표는 기록하지 않는다)
  const [outcome, setOutcome] = useState<WalkOutcome | null>(null);
  // 위치정보 이용약관 동의가 필요해 시트를 띄운다 (#506-S15)
  const [consentNeeded, setConsentNeeded] = useState(false);
  const [consentBusy, setConsentBusy] = useState(false);
  const [consentError, setConsentError] = useState("");
  const recorder = useRef<WalkRecorder | null>(null);
  const latest = useRef<{ latitude: number; longitude: number } | null>(null);
  const lastSampleAt = useRef(0);
  // 걷는 중에 동의 시트를 닫았다. 이 산책에서는 좌표 보내기가 403이어도 시트를 다시 띄우지 않는다 (#629 리뷰)
  const consentDismissed = useRef(false);

  const begin = useCallback((next: Walk, active: WalkRecorder) => {
    recorder.current = active;
    lastSampleAt.current = 0;
    setWalk(next);
    setPoints([...active.points]);
    setNow(Date.now());
    setPhase("walking");
  }, []);

  // 새로고침 전에 걷던 산책이 있으면 이어 간다
  useEffect(() => {
    // 브라우저 저장소는 화면이 뜬 뒤에만 읽을 수 있어, 한 박자 뒤에 읽는다.
    if (!owner) return;
    const timer = setTimeout(() => {
      const resumed = walks.resume(owner, petId);
      if (resumed) begin(resumed.walk, resumed.recorder);
      else setPhase("idle");
    }, 0);
    return () => clearTimeout(timer);
  }, [walks, owner, petId, begin]);

  const send = useCallback(async () => {
    const active = recorder.current;
    if (!active) return;
    try {
      await active.flush();
      setUnsent(false);
    } catch (cause) {
      setUnsent(true);
      if (cause instanceof Error && "code" in cause && cause.code === "WALK_CLOSED") setClosed(true);
      // 걷는 중에 동의를 철회했거나 약관이 바뀌었다. 동의하면 남은 좌표를 다시 보낸다 (#506-S15)
      if (cause instanceof Error && "code" in cause && cause.code === "LOCATION_CONSENT_REQUIRED" && !consentDismissed.current) {
        setConsentNeeded(true);
      }
    }
  }, []);

  // 위치 보기: 걷는 동안만 켠다
  const walking = phase === "walking";
  useEffect(() => {
    if (!walking) return;
    if (!("geolocation" in navigator)) return;
    const id = navigator.geolocation.watchPosition(
      (position) => {
        latest.current = {
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
        };
        setLocation("ok");
      },
      (failure) => {
        // 위치를 못 받는 동안에는 마지막 좌표를 다시 쓰지 않는다. 새 위치를 받을 때까지 기록을 멈춘다.
        latest.current = null;
        setLocation(failure.code === failure.PERMISSION_DENIED ? "denied" : "waiting");
      },
      { enableHighAccuracy: true, maximumAge: 5000 },
    );
    return () => navigator.geolocation.clearWatch(id);
  }, [walking]);

  // 1초마다 시간을 갱신하고, 15초마다 지금 위치를 한 점으로 모은다
  useEffect(() => {
    if (!walking || !walk || !owner) return;
    const timer = setInterval(() => {
      const current = Date.now();
      setNow(current);
      const active = recorder.current;
      const position = latest.current;
      if (!active || !position || current - lastSampleAt.current < SAMPLE_INTERVAL_MS) return;
      const added = active.record({
        ...position,
        recordedAt: new Date(current).toISOString(),
      });
      lastSampleAt.current = current;
      if (!added) return;
      setPoints([...active.points]);
      walks.remember(owner, walk, active);
      if (active.pendingCount >= FLUSH_EVERY_POINTS) void send();
    }, 1000);
    return () => clearInterval(timer);
  }, [walking, walk, owner, walks, send]);

  // 걷는 동안 화면이 꺼지지 않게 한다(지원하는 브라우저에서만)
  useEffect(() => {
    if (!walking) return;
    let sentinel: { release(): Promise<void> } | null = null;
    const request = () => {
      const wakeLock = (navigator as Navigator & {
        wakeLock?: { request(type: "screen"): Promise<{ release(): Promise<void> }> };
      }).wakeLock;
      wakeLock?.request("screen").then((lock) => (sentinel = lock)).catch(() => {});
    };
    const onVisible = () => {
      if (document.visibilityState === "visible") request();
    };
    request();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      document.removeEventListener("visibilitychange", onVisible);
      void sentinel?.release().catch(() => {});
    };
  }, [walking]);

  // 서버에 산책 시작을 보낸다. 서버가 위치정보 동의가 없다고 하면 시트를 띄운다 (#506-S15)
  const startWalk = useCallback(async () => {
    if (!owner) return;
    // 새 산책에서는 다시 물어본다
    consentDismissed.current = false;
    setError("");
    setOutcome(null);
    setPhase("starting");
    try {
      const started = await walks.start(owner, petId);
      setClosed(false);
      setUnsent(false);
      latest.current = null;
      setLocation("waiting");
      begin(started.walk, started.recorder);
    } catch (cause) {
      setPhase("idle");
      if (cause instanceof Error && "code" in cause && cause.code === "LOCATION_CONSENT_REQUIRED") {
        setConsentNeeded(true);
        return;
      }
      setError(cause instanceof Error ? cause.message : "산책을 시작하지 못했어요.");
    }
  }, [walks, owner, petId, begin]);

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
    setConsentBusy(true);
    setConsentError("");
    try {
      await dependencies.member.agreeLocationConsent();
      // 세션을 다시 시작하면 이 화면이 다시 마운트돼 산책 상태를 잃는다. 계정만 다시 읽는다 (#629 리뷰)
      await reloadAccount();
      consentDismissed.current = false;
      setConsentNeeded(false);
      if (recorder.current && phase === "walking") void send();
      else await startWalk();
    } catch (cause) {
      setConsentError(cause instanceof Error ? cause.message : "동의를 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    } finally {
      setConsentBusy(false);
    }
  }, [dependencies.member, reloadAccount, phase, send, startWalk]);

  // 시트를 닫는다. 시작 전이면 산책을 하지 않고, 걷는 중이면 좌표는 보내지 못한 채 남는다
  const dismissLocationConsent = useCallback(() => {
    consentDismissed.current = true;
    setConsentNeeded(false);
    setConsentError("");
  }, []);

  const finish = useCallback(
    async (options: { flush: boolean } = { flush: true }) => {
      if (!walk || !recorder.current || !owner) return;
      setError("");
      setPhase("ending");
      try {
        setOutcome(await walks.end(owner, walk, recorder.current, options));
        setPhase("ended");
      } catch (cause) {
        setUnsent(true);
        setError(
          cause instanceof Error ? cause.message : "산책을 끝내지 못했어요.",
        );
        setPhase("walking");
      }
    },
    [walk, owner, walks],
  );

  // 서버가 이미 닫은 산책은 이어 갈 수 없으니 기록을 비운다
  const leave = useCallback(() => {
    if (owner) walks.forget(owner, petId);
  }, [walks, owner, petId]);

  const supported = typeof navigator === "undefined" || "geolocation" in navigator;
  const seconds = walk ? phase === "ended" && outcome ? walkSeconds({ ...walk, ...outcome, points }) : elapsedSeconds(walk.startedAt, now) : 0;
  return {
    phase,
    walk,
    points,
    seconds,
    location: supported ? location : ("unsupported" as LocationState),
    error,
    unsent,
    closed,
    outcome,
    start,
    finish,
    leave,
    consentNeeded,
    consentBusy,
    consentError,
    agreeLocationConsent,
    dismissLocationConsent,
  };
}
