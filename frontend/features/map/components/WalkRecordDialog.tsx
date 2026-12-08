"use client";
import { useEffect, useId, useRef } from "react";
import { createPortal } from "react-dom";
import { Icon } from "@/components/Icon";
import type { WalkRecord } from "../types/WalkRecord";
import { formatDistance, formatDuration, pathDistance } from "../utils/walk";
import { formatMinutes, walkMinutes, walkSeconds } from "../utils/walkRecord";
import { walkRecordDialogView } from "../utils/walkRecordDialog";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { NaverWalkCanvas } from "./NaverWalkCanvas";
import { StaticWalkCanvas } from "./StaticWalkCanvas";
import { WalkActivitySummary } from "./WalkActivitySummary";
import { WalkShareButton } from "./WalkShareButton";
import { WalkDeleteButton } from "./WalkDeleteButton";
import s from "./WalkResultDialog.module.css";

type Props = {
  walk: WalkRecord;
  mode: string;
  // 데모 계정의 예시 산책. 공유만 보이고 지우지 않는다
  demo: boolean;
  clientId: string;
  mapUnavailable: boolean;
  onMapUnavailable: () => void;
  onDelete: () => Promise<void>;
  onClose: () => void;
};

// 산책 기록 하나를 띄우는 창(#1007-S17). 산책을 끝냈을 때의 결과 창과 같은 모양이다.
export function WalkRecordDialog({ walk, mode, demo, clientId, mapUnavailable, onMapUnavailable, onDelete, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const view = walkRecordDialogView(walk, demo);
  const distance = formatDistance(pathDistance(walk.points));
  const hasGap = walk.points.slice(1).some((point) => point.breakBefore);
  const { items, status: activityStatus, retry: retryActivities } = useWalkActivities(walk.walkId);
  const canvas = { points: walk.points, activities: items, current: walk.points.at(-1) ?? null };
  useEffect(() => {
    const element = dialog.current;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    element?.showModal();
    return () => { element?.close(); document.body.style.overflow = previousOverflow; };
  }, []);
  return createPortal(<dialog ref={dialog} className={s.dialog} data-mode={mode} aria-labelledby={title}
    onCancel={(event) => { event.preventDefault(); onClose(); }}
    onClick={(event) => {
      if (event.target !== event.currentTarget) return;
      const rect = event.currentTarget.getBoundingClientRect();
      if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) onClose();
    }}>
    <header className={s.header}>
      <div>
        <p>함께 걸은 발자국</p>
        <h2 id={title}>{view.title}</h2>
        <p className={s.range}>{view.range}{view.interrupted && <span className={s.badge}>중단</span>}</p>
      </div>
      <button type="button" className={s.close} aria-label="산책 기록 닫기" onClick={onClose} autoFocus><Icon name="close" size={21} /></button>
    </header>
    <div className={s.content}>
      <div className={s.map}>
        {walk.points.length > 0
          ? clientId && !mapUnavailable
            ? <NaverWalkCanvas {...canvas} fitRoute clientId={clientId} onUnavailable={onMapUnavailable} />
            : <StaticWalkCanvas {...canvas} />
          : <div className={s.empty}><Icon name="route" size={32} /><p>기록된 위치가 없어요</p><span>다음 산책에는 위치 권한을 확인해 주세요.</span></div>}
        {walk.points.length > 0 && (!clientId || mapUnavailable) && <span className={s.mapLabel}>예시 지도 위의 기록 경로</span>}
      </div>
      <dl className={s.metrics}>
        <div><dt><Icon name="route" size={17} />이동 거리</dt><dd>{distance.value}<span>{distance.unit}</span></dd></div>
        <div><dt><Icon name="clock" size={17} />이동 시간</dt><dd>{formatDuration(walkSeconds(walk))}</dd></div>
      </dl>
      <WalkActivitySummary activities={items} />
      {hasGap && <p className={s.warning}>점선은 위치를 기록하지 못한 구간이며, 거리에 포함되지 않아요.</p>}
    </div>
    {(view.canShare || view.canDelete) && <footer className={s.actions}>
      {view.canShare && <WalkShareButton activityStatus={activityStatus} retryActivities={retryActivities}
        mapWalkId={demo ? null : walk.walkId} points={walk.points} activities={items}
        date={view.day} distance={`${distance.value}${distance.unit}`}
        duration={formatMinutes(walkMinutes(walk))} />}
      {view.canDelete && <WalkDeleteButton onDelete={onDelete} />}
    </footer>}
  </dialog>, document.body);
}
