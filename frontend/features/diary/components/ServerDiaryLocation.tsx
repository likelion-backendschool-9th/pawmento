"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import type { useDiaryAutoLocation } from "../hooks/useDiaryAutoLocation";
import { LocationPicker } from "@/features/map/components/LocationPicker";
import { useSelectedPetContext } from "@/features/pet/hooks/SelectedServerPet";
import type { PinMode } from "@/features/map/utils/pinMarkup";
import type { DiaryLocation, DiaryLocationInput } from "../types/DiaryLocation";
import styles from "@/features/map/components/LocationPicker.module.css";

/** 확정한 선택만 작성 화면에 전달한다. 지도에서 취소한 변경은 저장하지 않는다. */
export function ServerDiaryLocation({ petId, mode, previous, value, disabled, onChange, auto, canUsePhotoLocation }: {
  auto: ReturnType<typeof useDiaryAutoLocation>; canUsePhotoLocation: boolean;
  petId: string; mode: PinMode; previous: DiaryLocation | null | undefined;
  value: DiaryLocationInput | undefined; disabled: boolean;
  onChange: (value: DiaryLocationInput | undefined) => void;
}) {
  const selection = useSelectedPetContext();
  const [open, setOpen] = useState(false);
  const opener = useRef<HTMLButtonElement>(null);
  const effective = value ?? previous;
  const sameAutomaticLocation = previous?.mode === "AUTO" && (
    (value === undefined && auto.candidate === undefined) ||
    (auto.candidate && auto.candidate.sourceAssetId === previous.sourceAssetId &&
      auto.candidate.latitude === previous.latitude && auto.candidate.longitude === previous.longitude));
  const selectedName = effective?.mode === "MANUAL" ? effective.placeName
    : sameAutomaticLocation ? previous?.placeName : null;
  const point = effective?.mode === "MANUAL" && effective.latitude !== null && effective.longitude !== null
    ? { latitude: effective.latitude, longitude: effective.longitude, placeName: selectedName ?? null }
    : effective?.mode === "AUTO" && auto.candidate
      ? { latitude: auto.candidate.latitude, longitude: auto.candidate.longitude, placeName: selectedName ?? null }
      : effective?.mode === "AUTO" && sameAutomaticLocation && previous?.latitude != null && previous.longitude != null
        ? { latitude: previous.latitude, longitude: previous.longitude, placeName: selectedName ?? null } : null;
  const { subscribe, getSnapshot } = selection;
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status !== "ready" || next.pet?.id !== petId) setOpen(false);
  }), [subscribe, getSnapshot, petId]);
  function close() { setOpen(false); }
  return <section className={styles.field} aria-label="다이어리 위치">
    <span className={styles.fieldLabel}>장소 (선택)</span>
    {effective && effective.mode !== "NONE" ? <div className={styles.picked}>
      <span className={styles.pickedIcon}><Icon name="pin" size={18} /></span>
      <span className={styles.pickedText}><strong>{effective.mode === "AUTO"
        ? (auto.candidate === null ? "사진에 촬영 위치가 없어요" : selectedName || "사진의 촬영 위치")
        : selectedName || "지도에서 고른 위치"}</strong></span>
      <button ref={opener} type="button" className="text-link" disabled={disabled} onClick={() => setOpen(true)}>바꾸기</button>
      <button type="button" className="text-link" disabled={disabled} onClick={() => onChange({ mode: "NONE" })}>지우기</button>
    </div> : <button ref={opener} type="button" className={styles.attach} disabled={disabled} onClick={() => setOpen(true)}><Icon name="pin" size={18} />지도에서 위치 붙이기</button>}
    <div className={styles.locationOptions}>
      <button type="button" className="text-link" disabled={disabled || !canUsePhotoLocation || effective?.mode === "AUTO"} onClick={() => onChange({ mode: "AUTO" })}><Icon name="camera" size={16} />사진 위치 사용</button>
      {value && <button type="button" className="text-link" disabled={disabled} onClick={() => onChange(undefined)}>변경 취소</button>}
    </div>
    {effective?.mode === "AUTO" && <div aria-live="polite">
      {auto.loading && <p role="status">사진의 촬영 위치를 확인하고 있어요…</p>}
      {auto.error && <div role="alert"><p>{auto.error === "conflict" ? "기록이나 사진 상태가 달라졌어요. 작성 중인 내용은 유지했어요. 기록 상태를 확인한 뒤 사진 위치를 다시 확인해 주세요." : "사진 위치를 확인하지 못했어요. 위치를 다시 확인하거나 지도에서 선택해 주세요."}</p><button type="button" disabled={disabled} onClick={auto.retry}>사진 위치 다시 확인</button></div>}
      {auto.candidate === null && <p role="status">사진에서 촬영 위치를 찾지 못했어요. {auto.blocked ? "위치 사용에 동의한 원본 사진을 다시 선택하거나 지도에서 선택해 주세요." : "사진 위치 선택을 유지한 채 저장하면 동의 상태를 서버에서 다시 확인해요. 지도에서 선택하거나 위치 없이 기록할 수도 있어요."}</p>}
    </div>}
    {previous?.mode === "AUTO" && value === undefined && <p className={styles.fieldNote}>사진 구성을 바꾸면 저장할 때 사진 위치도 다시 계산돼요.</p>}
    <p className={styles.fieldNote}>저장한 위치는 현재 가족과 공유될 수 있어요.</p>
    {open && !disabled && <LocationPicker returnFocusRef={opener} requireLiveMap mode={mode} initial={point} onClose={close} onConfirm={location => {
      const current = getSnapshot();
      if (current.status !== "ready" || current.pet?.id !== petId) { close(); return; }
      onChange({ mode: "MANUAL", ...location }); close();
    }} />}
  </section>;
}
