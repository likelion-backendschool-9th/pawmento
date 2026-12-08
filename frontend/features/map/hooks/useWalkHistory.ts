"use client";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import type { WalkDayList, WalkDayNavigation } from "@/features/map/types/WalkRecord";
import {
  dayOfMonth,
  datesEndingAt,
  initialNavigation,
  msUntilNextSeoulMidnight,
  seoulDate,
  shiftDate,
  withoutDeletedWalks,
} from "@/features/map/utils/walkRecord";

function monthStart(date: string, offset = 0) {
  const [year, month] = date.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1 + offset, 1)).toISOString().slice(0, 10);
}

// 선택한 달을 읽어 달력과 날짜별 목록에 쓴다.
export function useWalkHistory(petId: string, initialDate?: string | null, refreshKey?: string) {
  const { dependencies, account } = useApp();
  // 화면 확인용 예시 산책은 데모 계정에만 보여 준다
  const sample = isDemoAccount(account);
  const [navigation, setNavigation] = useState<WalkDayNavigation>(() =>
    initialNavigation(seoulDate(Date.now()), initialDate),
  );
  const { today, selected } = navigation;
  const first = monthStart(selected);
  const last = shiftDate(monthStart(first, 1), -1);
  const through = last < today ? last : today;
  const [days, setDays] = useState<Record<string, WalkDayList>>({});
  const [failed, setFailed] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  // 이 화면에서 지운 산책. 지우기 전에 보낸 월간 조회가 늦게 와도 다시 보이지 않게 응답에서 뺀다(#967-S11)
  const deleted = useRef(new Set<string>());
  const dates = useMemo(() => datesEndingAt(last, dayOfMonth(last)), [last]);
  const queryDates = useMemo(() => dates.filter((date) => date <= through), [dates, through]);

  // 한국 날짜가 바뀌면 "오늘"과 다음 주 상한을 갱신한다. 자정 경계와 탭으로 돌아왔을 때 다시 계산한다.
  const syncToday = useCallback(() => {
    setNavigation((current) => {
      const now = seoulDate(Date.now());
      if (now === current.today) return current;
      return { ...current, today: now, selected: current.selected >= current.today || current.selected > now ? now : current.selected };
    });
  }, []);
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const schedule = () => {
      timer = setTimeout(() => {
        syncToday();
        schedule();
      }, msUntilNextSeoulMidnight(Date.now()) + 500);
    };
    schedule();
    const onVisible = () => {
      if (document.visibilityState === "visible") syncToday();
    };
    document.addEventListener("visibilitychange", onVisible);
    window.addEventListener("focus", syncToday);
    return () => {
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisible);
      window.removeEventListener("focus", syncToday);
    };
  }, [syncToday]);

  useEffect(() => {
    let cancelled = false;
    // 읽기 시작을 한 박자 미뤄 효과 안에서 바로 상태를 바꾸지 않는다.
    const timer = setTimeout(() => {
      setLoading(true);
      setError("");
      dependencies.walkHistory
        .listDays(petId, queryDates, { sample })
        .then((result) => {
          if (cancelled) return;
          setDays((current) => ({ ...current, ...withoutDeletedWalks(result.byDate, deleted.current) }));
          setFailed(result.failed);
        })
        .catch((cause) => {
          if (!cancelled)
            setError(cause instanceof Error ? cause.message : "산책 기록을 불러오지 못했어요.");
        })
        .finally(() => {
          if (!cancelled) setLoading(false);
        });
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [dependencies, petId, queryDates, sample, attempt, refreshKey]);

  const moveMonth = useCallback((direction: -1 | 1) => {
    setNavigation((current) => {
      const next = monthStart(current.selected, direction);
      if (next > current.today) return current;
      const selected = next === monthStart(current.today) ? current.today : next;
      return { ...current, selected };
    });
  }, []);
  const select = useCallback(
    (date: string) => setNavigation((current) => ({ ...current, selected: date })),
    [],
  );

  // 산책 기록을 지우고 읽어 둔 날짜 목록에서도 뺀다. 그날 남은 산책이 없으면 달력의 점도 사라진다(#967-S11)
  const removeWalk = useCallback(async (walkId: string) => {
    await dependencies.walkHistory.deleteWalk(walkId);
    deleted.current.add(walkId);
    setDays((current) => withoutDeletedWalks(current, deleted.current));
  }, [dependencies]);

  const current = days[selected];
  return {
    removeWalk,
    today,
    dates,
    days,
    selected,
    select,
    walks: current?.walks ?? [],
    sample: Object.values(days).some((day) => day.sample),
    // 선택한 날을 아직 못 읽었거나 읽는 중이다
    pending: loading && !current,
    failedSelected: failed.includes(selected),
    error,
    canGoNext: first < monthStart(today),
    moveMonth,
    // 다시 불러올 때 날짜가 바뀌었는지도 함께 확인한다
    retry: () => {
      syncToday();
      setAttempt((count) => count + 1);
    },
  };
}
