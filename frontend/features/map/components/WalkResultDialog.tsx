"use client";
import { useEffect, useId, useRef } from "react";
import { createPortal } from "react-dom";
import { Icon } from "@/components/Icon";
import type { WalkOutcome, WalkPoint } from "../types/Walk";
import { formatDistance, formatDuration, isDemoWalkId, pathDistance } from "../utils/walk";
import { NaverWalkCanvas } from "./NaverWalkCanvas";
import { StaticWalkCanvas } from "./StaticWalkCanvas";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { formatMonthDay } from "../utils/walkRecord";
import { WalkShareButton } from "./WalkShareButton";
import { WalkActivitySummary } from "./WalkActivitySummary";
import s from "./WalkResultDialog.module.css";

type Props = {
  walkId: string;
  date: string;
  points: WalkPoint[];
  seconds: number;
  outcome: WalkOutcome;
  clientId: string;
  mode: "ACTIVE" | "GARDEN";
  mapUnavailable: boolean;
  onMapUnavailable: () => void;
  onClose: () => void;
};

export function WalkResultDialog({ walkId, date, points, seconds, outcome, clientId, mode, mapUnavailable, onMapUnavailable, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const distance = formatDistance(pathDistance(points));
  const partial = outcome.status === "INTERRUPTED" || !outcome.complete;
  const hasGap = points.slice(1).some((point) => point.breakBefore);
  const { items, status: activityStatus, retry: retryActivities } = useWalkActivities(walkId);
  const canvas = { points, activities: items, current: points.at(-1) ?? null };
  useEffect(() => {
    const element = dialog.current;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    element?.showModal();
    return () => { element?.close(); document.body.style.overflow = previousOverflow; };
  }, []);
  return createPortal(<dialog ref={dialog} className={s.dialog} data-mode={mode} aria-labelledby={title} onCancel={(event) => { event.preventDefault(); onClose(); }} onClick={(event) => { if (event.target === event.currentTarget) { const rect = event.currentTarget.getBoundingClientRect(); if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) onClose(); } }}>
    <header className={s.header}>
      <div><p>함께 걸은 발자국</p><h2 id={title}>오늘의 산책</h2></div>
      <button type="button" className={s.close} aria-label="산책 결과 닫기" onClick={onClose} autoFocus><Icon name="close" size={21} /></button>
    </header>
    <div className={s.content}>
      <div className={s.map}>
        {points.length > 0 ? clientId && !mapUnavailable ? <NaverWalkCanvas {...canvas} fitRoute clientId={clientId} onUnavailable={onMapUnavailable} /> : <StaticWalkCanvas {...canvas} /> : <div className={s.empty}><Icon name="route" size={32} /><p>기록된 위치가 없어요</p><span>다음 산책에는 위치 권한을 확인해 주세요.</span></div>}
        {points.length > 0 && (!clientId || mapUnavailable) && <span className={s.mapLabel}>예시 지도 위의 기록 경로</span>}
      </div>
      <dl className={s.metrics}>
        <div><dt><Icon name="route" size={17} />이동 거리</dt><dd>{distance.value}<span>{distance.unit}</span></dd></div>
        <div><dt><Icon name="clock" size={17} />이동 시간</dt><dd>{formatDuration(seconds)}</dd></div>
      </dl>
      <WalkActivitySummary activities={items} />
      {hasGap && <p className={s.warning}>점선은 위치를 기록하지 못한 구간이며, 거리에 포함되지 않아요.</p>}
      {partial && <p className={s.warning} role="status">일부 경로는 서버에 저장되지 않았을 수 있어요.</p>}
    </div>
    <footer className={s.actions}>
      <WalkShareButton activityStatus={activityStatus} retryActivities={retryActivities} mapWalkId={isDemoWalkId(walkId) ? null : walkId} points={points} activities={items} date={formatMonthDay(date)} distance={`${distance.value} ${distance.unit}`} duration={formatDuration(seconds)} />
      <button className={s.confirm} type="button" onClick={onClose}>확인</button>
    </footer>
  </dialog>, document.body);
}
