"use client";
import Link from "next/link";
import { useCallback, useLayoutEffect, useRef, useState } from "react";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import type { ServerPet } from "../../pet/types/ServerPet";
import { NaverMapCanvas } from "./NaverMapCanvas";
import { useServerMemoryPins } from "../hooks/useServerMemoryPins";
import { DEFAULT_MAP_CENTER } from "../utils/mapCanvas";
import { clampBounds, isValidBounds } from "../utils/mapBounds";
import type { MapBounds } from "../types/MapBounds";
import { pinMarkup } from "../utils/pinMarkup";
import { ServerMapNavigation } from "./ServerMapNavigation";
import styles from "./MapScreen.module.css";
import layout from "./ServerMemoryPin.module.css";

export function ServerMemoryPinScreen({ petId }: { petId: string }) {
  const { state, getSnapshot, subscribe } = useSelectedPetContext();
  const [confirmed, setConfirmed] = useState(() => state.status === "ready" && state.pet?.id === petId ? state.pet : null);
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status === "ready" && next.pet?.id === petId) setConfirmed(next.pet);
    else if (["forbidden", "missing", "session-lost"].includes(next.status) || (next.requestedId && next.requestedId !== petId)) setConfirmed(null);
  }), [subscribe, getSnapshot, petId]);
  const ready = state.status === "ready" && state.pet?.id === petId;
  const pet = ready ? state.pet : confirmed;
  if (!pet) return <ServerPetStatus />;
  return <>{!ready && <ServerPetStatus />}<div inert={!ready}>
    <MemoryPins key={`${pet.id}:${pet.mode}`} pet={pet} ready={ready} />
  </div></>;
}
function MemoryPins({ pet, ready }: { pet: ServerPet; ready: boolean }) {
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const [failed, setFailed] = useState(false), [attempt, setAttempt] = useState(0);
  const [bounds, setBounds] = useState<MapBounds | null>(null);
  const [selection, setSelection] = useState<{ key: string; id: string | null } | null>(null);
  const unavailable = !clientId || failed;
  const query = useServerMemoryPins(pet.id, pet.mode, bounds, ready && !unavailable);
  const pins = query.data?.pins ?? [];
  const selectedId = selection?.key === query.key ? selection.id : null;
  const selected = pins.find(pin => pin.diaryId === selectedId) ?? null;
  const sheet = useRef<HTMLElement>(null);
  const changeBounds = useCallback((raw: MapBounds) => {
    const next = clampBounds(raw);
    if (!isValidBounds(next)) { setFailed(true); return; }
    setBounds(previous => previous && previous.minLatitude === next.minLatitude && previous.maxLatitude === next.maxLatitude && previous.minLongitude === next.minLongitude && previous.maxLongitude === next.maxLongitude ? previous : next);
  }, []);
  const choose = (id: string | null) => setSelection({ key: query.key, id });
  useLayoutEffect(() => {
    if (selected) sheet.current?.scrollIntoView({ block: "nearest", behavior: "auto" });
  }, [selected]);
  return <div className={layout.screen}>
    <CollectionHeading title="추억 지도" body="소중한 순간을 장소마다 다시 만나요." />
    <ArchiveNavigation petId={pet.id} active="map" />
    <ServerMapNavigation petId={pet.id} view="pins" />
    <div className={styles.stage} data-mode={pet.mode} aria-busy={!unavailable && !query.data && !query.error}>
      {!unavailable && <NaverMapCanvas key={attempt} clientId={clientId} center={DEFAULT_MAP_CENTER} mode={pet.mode} pins={pins} selectedId={selectedId} onSelect={choose} onBoundsChange={changeBounds} onUnavailable={() => setFailed(true)} />}
      {unavailable ? <div className={styles.message} role="alert"><strong>지도를 불러오지 못했어요</strong><p>지도 연결을 확인한 뒤 다시 시도해 주세요.</p><button type="button" className="button secondary" onClick={() => { setFailed(false); setBounds(null); setAttempt(n => n + 1); query.retry(); }}>지도 다시 보기</button></div>
        : query.offline ? <div className={styles.message} role="status">화면으로 돌아오거나 인터넷에 연결하면 접근 권한을 다시 확인해요.</div>
        : query.error ? <div className={styles.message} role="alert"><strong>기억을 불러오지 못했어요</strong><p>{query.error === "missing" ? "반려동물 정보를 다시 확인해 주세요." : "현재 지도 영역의 기억을 확인하지 못했어요."}</p><button type="button" className="button secondary" onClick={query.retry}>다시 불러오기</button></div>
        : !query.data ? <div className={styles.message} role="status">이 지역의 기억을 불러오고 있어요…</div>
        : pins.length === 0 ? <div className={styles.message} role="status"><strong>이 지역에는 붙인 기억이 아직 없어요</strong><p>다이어리에 위치를 남기면 이곳에서 다시 만날 수 있어요.</p><Link className="button secondary" href={`/pets/${pet.id}/diary/new`}>다이어리 쓰기</Link></div>
        : !selected && <div className={styles.chip} role="status"><span className={styles.chipIcon} aria-hidden="true" dangerouslySetInnerHTML={{ __html: pinMarkup(pet.mode).replace(/width="\d+" height="\d+"/, 'width="18" height="26"') }} />이 지역의 기억 <b>{pins.length}{pet.mode === "GARDEN" ? "송이" : "개"}</b></div>}
      {query.data?.truncated && <p className={styles.notice} role="status">기억이 많아서 일부만 보여요. 지도를 확대해 보세요.</p>}
    </div>
    {selected && <aside ref={sheet} className={styles.sheet} aria-label="선택한 기억">
      <p className={styles.eyebrow}>{pet.mode === "GARDEN" ? "기억의 정원" : "기억의 장소"}</p><h2>{selected.placeName?.trim() || "이름 없는 장소"}</h2>
      <Link className="button primary" href={`/pets/${pet.id}/diary/${selected.diaryId}`}>기억 펼쳐보기</Link>
    </aside>}
    {pins.length > 0 && <details className={layout.list}><summary>이 지역의 기억 목록</summary><ul>{pins.map(pin => <li key={pin.diaryId}><button type="button" aria-pressed={selectedId === pin.diaryId} onClick={() => choose(pin.diaryId)}>{pin.placeName?.trim() || "이름 없는 장소"}</button></li>)}</ul></details>}
  </div>;
}
