"use client";
import { useState } from "react";
import { NaverPickerCanvas } from "@/features/map/components/NaverPickerCanvas";
import { pinMarkup, type PinMode } from "@/features/map/utils/pinMarkup";
import type { MapPoint } from "@/features/map/types/MapBounds";
import type { DiaryLocation } from "../types/DiaryLocation";
import styles from "./SavedDiaryLocation.module.css";

/** 서버가 반환한 저장 좌표만 표시한다. 위치 없음이나 좌표 없는 AUTO를 예시 위치로 대체하지 않는다. */
export function SavedDiaryLocation({ location, mode, preview = false }: { preview?: boolean; location: DiaryLocation | null | undefined; mode: PinMode }) {
  if (!location || location.mode === "NONE" || location.latitude === null || location.longitude === null) return null;
  return <LocationPreview key={`${mode}:${location.latitude}:${location.longitude}`} point={{ latitude: location.latitude, longitude: location.longitude }} name={location.placeName?.trim() || "기록한 위치"} mode={mode} preview={preview} />;
}

function LocationPreview({ point, name, mode, preview }: { preview: boolean; point: MapPoint; name: string; mode: PinMode }) {
  // 좌표가 바뀌면 상위 key로 새 지도를 만든다. 상태 변경으로 같은 지도의 중심을 다시 설정하지 않는다.
  const [center] = useState(point);
  const [stage, setStage] = useState<"loading" | "ready" | "failed">("loading");
  const [attempt, setAttempt] = useState(0);
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const unavailable = !clientId || stage === "failed";
  return <section className={styles.location} aria-label={preview ? "사진 위치 미리보기" : "기억한 장소"}>
    <header><span>{preview ? "사진 위치 미리보기" : "기억한 장소"}</span><h2>{name}</h2></header>
    <div className={styles.map} aria-busy={!unavailable && stage === "loading"}>
      {!unavailable && <div className={styles.picture} role="img" aria-label={`${name}의 저장된 위치 지도`} aria-hidden={stage !== "ready"}>
        <div inert className={styles.canvas}>
          <NaverPickerCanvas key={attempt} clientId={clientId} center={center} onCenterChange={() => {}} onReady={() => setStage("ready")} onUnavailable={() => setStage("failed")} />
        </div>
        {stage === "ready" && <span className={styles.pin} aria-hidden="true" dangerouslySetInnerHTML={{ __html: pinMarkup(mode) }} />}
      </div>}
      {stage !== "ready" || unavailable ? <div className={styles.state} role="status">
        <p>{unavailable ? preview ? "사진 위치는 확인했어요. 지도를 불러오지 못했어요." : "장소는 저장되어 있어요. 지도를 불러오지 못했어요." : "기억한 장소를 펼치고 있어요…"}</p>
        {unavailable && clientId && <button type="button" className="button secondary" onClick={() => { setStage("loading"); setAttempt(value => value + 1); }}>지도 다시 보기</button>}
      </div> : null}
    </div>
  </section>;
}
