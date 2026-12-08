"use client";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { Icon } from "@/components/Icon";
import { CollectionHeading } from "@/components/CollectionHeading";
import type { MapBounds } from "@/features/map/types/MapBounds";
import type { MapPinList } from "@/features/map/types/MapPin";
import { DEFAULT_MAP_CENTER } from "../utils/mapCanvas";
import { NaverMapCanvas } from "./NaverMapCanvas";
import { StaticMapCanvas } from "./StaticMapCanvas";
import { pinDetail } from "../utils/pinDetail";
import { pinMarkup, type PinMode } from "../utils/pinMarkup";
import { usePetWalkSession, useWalkMapView } from "../hooks/WalkSessionProvider";
import { useWalkActivities } from "../hooks/useWalkActivities";
import { useWalkPreview } from "../hooks/useWalkPreview";
import { useWalkHeading } from "../hooks/useWalkHeading";
import { followAfter, INITIAL_FOLLOWING } from "../utils/walkFollow";
import { MyLocationButton } from "./MyLocationButton";
import { WalkWidget } from "./WalkWidget";
import { NaverWalkCanvas } from "./NaverWalkCanvas";
import { StaticWalkCanvas } from "./StaticWalkCanvas";
import { seoulDate, walkSeconds } from "../utils/walkRecord";
import { WalkResultDialog } from "./WalkResultDialog";
import { WalkHistory } from "./WalkHistory";
import { MemoryMapSwitch } from "./MemoryMapSwitch";
import { useMemoryMapLocation } from "./MemoryMapLocation";
import styles from "./MapScreen.module.css";

type Props = {
  pet: { id: string; name: string; mode: PinMode };
  // 일기 상세 화면이 열 수 있는 기록인가(브라우저에 저장된 기록만 연다)
  canOpenDiary: (diaryId: string) => boolean;
  // 기본은 산책가기. 기존 산책 기록 주소는 walks로 들어온다.
  initialView?: "outing" | "pins" | "walks";
  // 산책 길을 처음 열 날짜(YYYY-MM-DD)
  initialDate?: string | null;
  server?: boolean;
  ready?: boolean;
};

const REQUEST_DELAY_MS = 250;

export function MapScreen({
  pet,
  canOpenDiary,
  initialView = "outing",
  initialDate = null,
  server = false,
  ready = true,
}: Props) {
  const { dependencies, account } = useApp();
  const standaloneWalk = /^\/pets\/[^/]+\/map\/walk\/?$/.test(usePathname());
  // 화면 확인용 예시 핀은 데모 계정에만 보여 준다
  const sample = isDemoAccount(account);
  const { session, otherPetId, completed, dismissResult } = usePetWalkSession(
    pet.id, pet.name, ready && (!server || initialView === "outing"),
  );
  const activities = useWalkActivities(session?.walk?.walkId ?? null);
  const preparing = !!session && session.phase !== "walking" && session.phase !== "ending";
  const preview = useWalkPreview(standaloneWalk && ready && !!account && !account.locationConsentRequired && !session?.consentNeeded);
  const photos = activities.items.filter(({ kind }) => kind === "photo");
  const gpsStatus = preparing ? preview.state : session?.location;
  const gpsReady = gpsStatus === "ready" || gpsStatus === "ok";
  const walkCanvasProps = {
    activities: preparing ? [] : photos,
    points: preparing ? [] : session?.points ?? [],
    current: (preparing ? null : session?.points.at(-1)) ?? preview.fix?.point ?? null,
  };
  // 산책 지도가 내 위치를 따라가는지(#1007-R1)와 점 앞 빛줄기 방향(#1007-R2)
  const [following, setFollowing] = useState(INITIAL_FOLLOWING);
  const [recenter, setRecenter] = useState(0);
  const walkHeading = useWalkHeading(walkCanvasProps.points);
  const gpsBlocked = gpsStatus === "denied" || gpsStatus === "unavailable" || gpsStatus === "unsupported";
  const garden = pet.mode === "GARDEN";
  // Client ID는 공개되는 값이다. 빌드할 때 번들에 들어간다.
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const [naverFailed, setNaverFailed] = useState(false);
  const [bounds, setBounds] = useState<MapBounds | null>(null);
  const [result, setResult] = useState<MapPinList | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const request = useRef(0);
  // 산책 세션은 탭을 바꿔도 유지하고, 각 탭의 표시 내용만 나눈다.
  const view = initialView;
  const diaryMap = view === "pins" || (view === "walks" && garden);
  const router = useRouter();
  const openOuting = useCallback(() => router.push(`/pets/${pet.id}/map/walk`), [router, pet.id]);
  useWalkMapView(pet.id, view === "outing", openOuting);
  const [history, setHistory] = useState({ date: initialDate, walkId: completed?.walk.walkId ?? null });
  // 이미 열린 데모 화면에서 새로 끝난 산책만 날짜 선택에 반영한다.
  if (!server && initialDate === null && completed && history.walkId !== completed.walk.walkId) {
    setHistory({ date: seoulDate(completed.walk.startedAt), walkId: completed.walk.walkId });
  }
  const onHistoryDateChange = useCallback((date: string) => {
    setHistory((current) => current.date === date ? current : { ...current, date });
  }, []);
  const walkAction = useRef<HTMLButtonElement>(null);
  const locate = useMemoryMapLocation();
  const sheet = useRef<HTMLElement>(null);

  useEffect(() => {
    if (view !== "pins" || !bounds) return;
    const current = ++request.current;
    const timer = setTimeout(() => {
      setLoading(true);
      setError("");
      dependencies.map
        .listPins(pet.id, bounds, { sample })
        .then((list) => {
          if (current !== request.current) return; // 더 최근 요청이 있으면 버린다
          setResult(list);
          setSelectedId((id) =>
            list.pins.some((pin) => pin.diaryId === id) ? id : null,
          );
        })
        .catch((cause) => {
          if (current !== request.current) return;
          setError(
            cause instanceof Error
              ? cause.message
              : "기억을 불러오지 못했어요.",
          );
        })
        .finally(() => {
          if (current === request.current) setLoading(false);
        });
    }, REQUEST_DELAY_MS);
    return () => clearTimeout(timer);
  }, [view, bounds, pet.id, dependencies, sample, attempt]);

  // 작은 화면에서는 지도 아래 선택 카드가 첫 화면 밖일 수 있어, 핀을 고르면 카드가 보이게 한다
  useEffect(() => {
    if (!selectedId) return;
    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    sheet.current?.scrollIntoView?.({ block: "nearest", behavior: reduce ? "auto" : "smooth" });
  }, [selectedId]);

  const onBoundsChange = useCallback(
    (next: MapBounds) => setBounds(next),
    [],
  );
  const pins = result?.pins ?? [];
  const selected = pins.find((pin) => pin.diaryId === selectedId) ?? null;
  const unit = garden ? "송이" : "개";
  const canvasProps = {
    center: DEFAULT_MAP_CENTER,
    pins,
    selectedId,
    mode: pet.mode,
    onSelect: setSelectedId,
    onBoundsChange,
  };

  return (
    <>
      {/* 일반 모드의 산책 기록은 홈에서 들어오므로 다이어리 칸 없이 자체 제목을 쓴다(#979-S1) */}
      {diaryMap && <CollectionHeading
        title="추억 지도"
        body="추억을 남긴 장소를 지도에서 찾아봐요."
      />}
      {diaryMap && <ArchiveNavigation petId={pet.id} active="map" />}
      {diaryMap && <MemoryMapSwitch petId={pet.id} mode={pet.mode} view={view} />}
      {ready && view === "outing" && completed && <WalkResultDialog
        key={completed.walk.walkId}
        walkId={completed.walk.walkId}
        date={seoulDate(completed.walk.startedAt)}
        points={completed.points}
        seconds={walkSeconds({ ...completed.walk, ...completed.outcome, points: completed.points })}
        outcome={completed.outcome}
        clientId={clientId}
        mode={pet.mode}
        mapUnavailable={naverFailed}
        onMapUnavailable={() => setNaverFailed(true)}
        onClose={() => {
          dismissResult();
          requestAnimationFrame(() => {
            walkAction.current?.focus({ preventScroll: true });
          });
        }}
      />}
      {view === "outing" ? (
        <div className={styles.outing} data-standalone={standaloneWalk} data-preparing={preparing}>
          {standaloneWalk && <div className={styles.walkLinks}>
            <button type="button" className={styles.gpsBadge} data-ready={gpsReady}
              onClick={() => { preview.retry(); if (!preparing) session?.retryLocation(); }}
              disabled={!account || !!account.locationConsentRequired || !!session?.consentNeeded}
              aria-label={`${gpsReady ? "GPS 좋음" : gpsStatus === "weak" ? "GPS 신호 약함" : gpsStatus === "denied" || gpsStatus === "unavailable" || gpsStatus === "unsupported" ? "GPS 사용 불가" : "GPS 확인 대기"}, 내 위치 다시 확인`}
              title="내 위치 다시 확인">
              <i aria-hidden="true"><b /><b /><b /><b /></i>
            </button>
          </div>}
          <div className={styles.stage} data-mode={pet.mode}>
            {clientId && !naverFailed ? (
              <>
                <NaverWalkCanvas {...walkCanvasProps} clientId={clientId} onUnavailable={() => setNaverFailed(true)}
                  following={following} recenter={recenter} heading={walkHeading.heading}
                  onUserMove={() => setFollowing((value) => followAfter(value, "userMove"))} />
                <div className={styles.locateDock}>
                  <MyLocationButton
                    reading={following && !walkCanvasProps.current && !gpsBlocked}
                    located={following && !!walkCanvasProps.current}
                    supported={gpsStatus !== "unsupported"}
                    onPress={() => {
                      setFollowing((value) => followAfter(value, "locate"));
                      setRecenter((value) => value + 1);
                      walkHeading.enable();
                    }}
                  />
                </div>
              </>
            ) : <StaticWalkCanvas {...walkCanvasProps} />}
          </div>
          {session ? <WalkWidget session={session} actionRef={walkAction} addActivity={activities.add} photoCount={photos.length} /> : otherPetId ? (
            <div role="status">
              <p>다른 반려동물과 산책 중이에요.</p>
              <Link href={`/pets/${otherPetId}/map/walk`}>진행 중인 산책으로 돌아가기</Link>
            </div>
          ) : <p role="status">산책을 확인하고 있어요…</p>}
        </div>
      ) : view === "walks" ? (
        <WalkHistory key={`history-${history.walkId ?? "initial"}`} pet={pet} standalone={!garden} initialDate={history.date} onDateChange={onHistoryDateChange} refreshKey={server ? completed?.walk.walkId : undefined} />
      ) : (
      <>
      <div className={styles.stage} data-mode={pet.mode} aria-busy={loading}>
        {clientId && !naverFailed ? (
          <NaverMapCanvas
            {...canvasProps}
            clientId={clientId}
            onUnavailable={() => setNaverFailed(true)}
            me={locate.me}
          />
        ) : (
          <StaticMapCanvas {...canvasProps} />
        )}

        {/* 기억이 하나도 없으면 칩을 숨기고, 핀을 선택하면 선택 카드에 자리를 내준다 */}
        {result && !error && pins.length > 0 && !selected && (
          <div className={styles.chip} role="status">
            <span
              className={styles.chipIcon}
              dangerouslySetInnerHTML={{
                __html: pinMarkup(pet.mode).replace(
                  /width="\d+" height="\d+"/,
                  'width="18" height="26"',
                ),
              }}
            />
            이 지역의 기억 <b>{pins.length}{unit}</b>
          </div>
        )}

        {result?.truncated && (
          <p className={styles.notice} role="status">
            기억이 많아서 일부만 보여요. 지도를 확대해 보세요.
          </p>
        )}

        {error && (
          <div className={styles.message} role="alert">
            <strong>기억을 불러오지 못했어요</strong>
            <p>{error}</p>
            <button
              type="button"
              className="button primary"
              onClick={() => setAttempt((count) => count + 1)}
            >
              다시 불러오기
            </button>
          </div>
        )}

        {/* 핀이 없는 지역에도 지도를 가리는 안내를 띄우지 않는다(#967-S3) */}
        {/* 내 위치는 실제 지도에서만 옮길 수 있다. 예시 지도에서는 버튼을 숨겨 위치를 읽지 않는다(#967-S4) */}
        {clientId && !naverFailed && locate.button}
        {locate.notice}
      </div>
        {selected && (
          <aside ref={sheet} className={styles.sheet} aria-label="선택한 기억">
            <p className={styles.eyebrow}>{garden ? "기억의 정원" : "기억의 장소"}</p>
            <h2>{selected.placeName ?? "이름 없는 장소"}</h2>
            {(() => {
              const detail = pinDetail(
                Boolean(result?.sample),
                canOpenDiary(selected.diaryId),
              );
              if (detail === "OPEN")
                return (
                  <Link
                    className="button primary"
                    href={`/pets/${pet.id}/diary/${selected.diaryId}`}
                  >
                    기억 펼쳐보기
                    <Icon name="arrow" size={17} />
                  </Link>
                );
              return (
                <p className={styles.muted}>
                  {detail === "SAMPLE"
                    ? "화면을 확인하기 위한 예시 기억이에요."
                    : "기억 상세 화면은 곧 열려요. 지금은 지도에서 장소만 볼 수 있어요."}
                </p>
              );
            })()}
          </aside>
        )}
      {result?.sample && (
        <p className={styles.note}>
          데모 계정에서는 서울숲 근처의 예시 기억을 보여 드려요. 로그인하면 내
          기록의 위치가 나타나요.
        </p>
      )}
      </>
      )}
    </>
  );
}
