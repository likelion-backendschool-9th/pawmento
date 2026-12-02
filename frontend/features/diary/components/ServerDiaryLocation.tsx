"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { LocationPicker } from "@/features/map/components/LocationPicker";
import { useSelectedPetContext } from "@/features/pet/hooks/SelectedServerPet";
import type { PinMode } from "@/features/map/utils/pinMarkup";
import type { DiaryLocation, DiaryLocationInput } from "../types/DiaryLocation";
import styles from "@/features/map/components/LocationPicker.module.css";

/** 확정한 선택만 작성 화면에 전달한다. 지도에서 취소한 변경은 저장하지 않는다. */
export function ServerDiaryLocation({ petId, mode, previous, value, disabled, onChange }: {
  petId: string; mode: PinMode; previous: DiaryLocation | null | undefined;
  value: DiaryLocationInput | undefined; disabled: boolean;
  onChange: (value: DiaryLocationInput | undefined) => void;
}) {
  const selection = useSelectedPetContext();
  const [open, setOpen] = useState(false);
  const opener = useRef<HTMLButtonElement>(null);
  const effective = value ?? previous;
  const point = effective?.mode === "MANUAL" && effective.latitude !== null && effective.longitude !== null
    ? { latitude: effective.latitude, longitude: effective.longitude, placeName: effective.placeName ?? null }
    : effective?.mode === "AUTO" && previous?.latitude != null && previous.longitude != null
      ? { latitude: previous.latitude, longitude: previous.longitude, placeName: previous.placeName } : null;
  const { subscribe, getSnapshot } = selection;
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status !== "ready" || next.pet?.id !== petId) setOpen(false);
  }), [subscribe, getSnapshot, petId]);
  function close() { setOpen(false); }
  return <section className={styles.field} aria-label="다이어리 위치">
    <span className={styles.fieldLabel}>장소 (선택)</span>
    {effective && effective.mode !== "NONE" && <div className={styles.picked}><span className={styles.pickedText}><strong>{("placeName" in effective ? effective.placeName : null) || "지도에서 고른 위치"}</strong></span></div>}
    {value?.mode === "NONE" && <p role="status">위치를 붙이지 않아요.</p>}
    <div className={styles.picked}>
      <button ref={opener} type="button" disabled={disabled} onClick={() => setOpen(true)}>{effective && effective.mode !== "NONE" ? "위치 바꾸기" : "지도에서 위치 붙이기"}</button>
      {effective && effective.mode !== "NONE" && <button type="button" disabled={disabled} onClick={() => onChange({ mode: "NONE" })}>위치 지우기</button>}
      {value && <button type="button" disabled={disabled} onClick={() => onChange(undefined)}>위치 변경 취소</button>}
    </div>
    {previous?.mode === "AUTO" && value === undefined && <p className={styles.fieldNote}>사진 구성을 바꾸면 저장할 때 사진 위치도 다시 계산돼요.</p>}
    <p className={styles.fieldNote}>저장한 위치는 현재 가족과 공유될 수 있어요.</p>
    {open && !disabled && <LocationPicker returnFocusRef={opener} requireLiveMap mode={mode} initial={point} onClose={close} onConfirm={location => {
      const current = getSnapshot();
      if (current.status !== "ready" || current.pet?.id !== petId) { close(); return; }
      onChange({ mode: "MANUAL", ...location }); close();
    }} />}
  </section>;
}
