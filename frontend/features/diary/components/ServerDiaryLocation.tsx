"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { SavedDiaryLocation } from "./SavedDiaryLocation";
import { diaryLocationPresentation } from "../utils/diaryLocationPresentation";
import { Icon } from "@/components/Icon";
import type { useDiaryAutoLocation } from "../hooks/useDiaryAutoLocation";
import { LocationPicker } from "@/features/map/components/LocationPicker";
import { useSelectedPetContext } from "@/features/pet/hooks/SelectedServerPet";
import type { PinMode } from "@/features/map/utils/pinMarkup";
import type { DiaryLocation, DiaryLocationCandidate, DiaryLocationInput } from "../types/DiaryLocation";
import { locationPickerStart, type LocationPickPurpose } from "../utils/photoAutoLocation";
import styles from "@/features/map/components/LocationPicker.module.css";

/** 확정한 선택만 작성 화면에 전달한다. 지도에서 취소한 변경은 저장하지 않는다.
 * autoDefault: 새 일기에서 사진 위치를 기본으로 쓰는 중이다(#678-R4). 후보가 있을 때만 AUTO로 보인다.
 * photo: 이 첨부 조합에서 확인한 사진 위치. 지도 선택 창의 시작점으로 쓴다(#678-S5).
 * beforePick: 지도를 열거나 사진 위치로 바꾸기 전에 부른다. 동의 시트나 안내를 띄웠으면 true를 돌려주고 진행하지 않는다(#678-S6) */
export function ServerDiaryLocation({ petId, mode, previous, value, disabled, onChange, auto, canUsePhotoLocation, attachmentsChanged, autoDefault = false, photo = null, beforePick, openRequest = 0, compact = false, visibilityNote }: {
  auto: ReturnType<typeof useDiaryAutoLocation>; canUsePhotoLocation: boolean; attachmentsChanged: boolean;
  petId: string; mode: PinMode; previous: DiaryLocation | null | undefined;
  value: DiaryLocationInput | undefined; disabled: boolean;
  onChange: (value: DiaryLocationInput | undefined) => void;
  visibilityNote?: string;
  compact?: boolean; autoDefault?: boolean; photo?: NonNullable<DiaryLocationCandidate> | null; beforePick?: (purpose: LocationPickPurpose) => boolean; openRequest?: number;
}) {
  const selection = useSelectedPetContext();
  const [open, setOpen] = useState(false);
  const opener = useRef<HTMLButtonElement>(null);
  // 사진 위치를 기본으로 쓰는 중이면 확인한 후보가 있을 때만 AUTO로 보인다. 후보가 없으면 지금처럼 "지도에서 위치 붙이기"다
  const shown: DiaryLocationInput | undefined = value ?? (autoDefault && auto.candidate ? { mode: "AUTO" } : undefined);
  const effective = shown ?? previous;
  const point = diaryLocationPresentation(previous, shown, auto.candidate, attachmentsChanged);
  const selectedName = point?.placeName;
  const showAuto = effective?.mode === "AUTO" || (autoDefault && !value);
  const locationLabel = selectedName || (point
    ? (effective?.mode === "AUTO" ? "사진의 촬영 위치" : "지도에서 고른 위치")
    : showAuto && auto.loading ? "사진 위치를 확인하고 있어요"
    : showAuto && auto.error ? "사진 위치를 확인하지 못했어요"
    : showAuto && auto.candidate === null ? "사진에 촬영 위치가 없어요"
    : "지도에서 위치 붙이기");
  const { subscribe, getSnapshot } = selection;
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status !== "ready" || next.pet?.id !== petId) setOpen(false);
  }), [subscribe, getSnapshot, petId]);
  // 동의 시트에서 동의하면 작성 화면이 openRequest를 올려 지도를 연다
  const [handledRequest, setHandledRequest] = useState(openRequest);
  if (openRequest !== handledRequest) { setHandledRequest(openRequest); if (!disabled) setOpen(true); }
  function close() { setOpen(false); }
  function pick() { if (!beforePick?.("pick")) setOpen(true); }
  function choosePhotoLocation() { if (!beforePick?.("auto")) onChange({ mode: "AUTO" }); }
  return <section className={compact ? `${styles.field} ${styles.inlineField}` : styles.field} aria-label="다이어리 위치">
    <span className={styles.fieldLabel}>장소 (선택)</span>
    {compact ? (
      <div className={styles.inlineRow}>
        <button ref={opener} type="button" className={styles.inlineTrigger} aria-haspopup="dialog" disabled={disabled} onClick={pick}>
          <Icon name="pin" size={18} />
          <span>{locationLabel}</span>
          <Icon name="chevron" size={16} />
        </button>
        {point && <button type="button" className={styles.inlineClear} aria-label="위치 빼기" disabled={disabled}
          onClick={() => onChange({ mode: "NONE" })}><Icon name="close" size={16} /></button>}
      </div>
    ) : effective && effective.mode !== "NONE" ? <div className={styles.picked}>
      <span className={styles.pickedIcon}><Icon name="pin" size={18} /></span>
      <span className={styles.pickedText}><strong>{effective.mode === "AUTO"
        ? (auto.candidate === null ? "사진에 촬영 위치가 없어요" : selectedName || "사진의 촬영 위치")
        : selectedName || "지도에서 고른 위치"}</strong></span>
      <button ref={opener} type="button" className="text-link" disabled={disabled} onClick={pick}>바꾸기</button>
      <button type="button" className="text-link" aria-label="위치 빼기" disabled={disabled} onClick={() => onChange({ mode: "NONE" })}>✕</button>
    </div> : <button ref={opener} type="button" className={styles.attach} disabled={disabled} onClick={pick}><Icon name="pin" size={18} />{autoDefault && auto.loading ? "사진 위치를 확인하고 있어요" : "지도에서 위치 붙이기"}</button>}
    {compact && <span className="visually-hidden" role="status">{showAuto && !auto.error ? locationLabel : ""}</span>}
    {(!compact || value) && <div className={styles.locationOptions}>
      {!compact && <button type="button" className="text-link" disabled={disabled || !canUsePhotoLocation || effective?.mode === "AUTO"} onClick={choosePhotoLocation}><Icon name="camera" size={16} />사진 위치 사용</button>}
      {value && <button type="button" className="text-link" disabled={disabled} onClick={() => onChange(undefined)}>{compact ? "위치 변경 취소" : "변경 취소"}</button>}
    </div>}
    {autoDefault && !value && auto.error && <div role="alert"><p>{auto.error === "location-consent" ? "위치정보 동의가 필요해요. 지도에서 위치를 붙이거나 위치 없이 기록할 수 있어요." : "사진 위치를 확인하지 못했어요. 다시 확인하거나 위치 없이 기록할 수 있어요."}</p><button type="button" disabled={disabled} onClick={auto.retry}>사진 위치 다시 확인</button><button type="button" className="text-link" disabled={disabled} onClick={() => onChange({ mode: "NONE" })}>위치 없이 기록</button></div>}
    {effective?.mode === "AUTO" && <div aria-live={compact ? undefined : "polite"}>
      {!compact && auto.loading && <p role="status">사진의 촬영 위치를 확인하고 있어요…</p>}
      {auto.error && <div role="alert"><p>{auto.error === "conflict" ? "기록이나 사진 상태가 달라졌어요. 작성 중인 내용은 유지했어요. 기록 상태를 확인한 뒤 사진 위치를 다시 확인해 주세요." : "사진 위치를 확인하지 못했어요. 위치를 다시 확인하거나 지도에서 선택해 주세요."}</p><button type="button" disabled={disabled} onClick={auto.retry}>사진 위치 다시 확인</button></div>}
      {auto.candidate === null && <p role={compact ? undefined : "status"}>사진에서 촬영 위치를 찾지 못했어요. {auto.blocked ? "위치 사용에 동의한 원본 사진을 다시 선택하거나 지도에서 선택해 주세요." : "사진 위치 선택을 유지한 채 저장하면 동의 상태를 서버에서 다시 확인해요. 지도에서 선택하거나 위치 없이 기록할 수도 있어요."}</p>}
    </div>}
    {!compact && effective?.mode === "AUTO" && auto.candidate && point && <div className={styles.autoPreview}>
      <SavedDiaryLocation preview mode={mode} location={{ mode: "AUTO", ...point, sourceAssetId: auto.candidate.sourceAssetId }} />
    </div>}
    {previous?.mode === "AUTO" && value === undefined && <p className={styles.fieldNote}>사진 구성을 바꾸면 저장할 때 사진 위치도 다시 계산돼요.</p>}
    <p className={styles.fieldNote}>{visibilityNote ?? "공유에 동의한 위치만 선택한 가족에게 보여요."}</p>
    {open && !disabled && <LocationPicker returnFocusRef={opener} requireLiveMap mode={mode} initial={locationPickerStart(point, photo)} onClose={close} onConfirm={location => {
      const current = getSnapshot();
      if (current.status !== "ready" || current.pet?.id !== petId) { close(); return; }
      onChange({ mode: "MANUAL", ...location }); close();
    }} />}
  </section>;
}
