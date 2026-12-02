"use client";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { MapBounds } from "@/features/map/types/MapBounds";
import { toViewportRatio } from "@/features/map/utils/mapBounds";
import { clusterCenter, clusterKey, clusterLabel, clusterPins } from "../utils/placeCluster";
import { haversineMeters } from "../utils/geo";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import {
  clusterZoomReady,
  markerShiftToVisible,
  STATIC_SPAN,
  staticSpanScale,
  staticSearchView,
  visibleCenterOffset,
  type ClusterZoomFocus,
  type PlaceCanvasProps,
} from "../utils/placeCanvas";
import { StaticMapBackdrop } from "./StaticMapBackdrop";
import mapStyles from "./MapScreen.module.css";
import styles from "./PlacesScreen.module.css";

// 지도 키가 없거나 네이버 지도를 불러오지 못할 때 쓰는 예시 지도다. 사용자가 움직일 수는 없고, 검색 결과를 누르면 그 지점으로 옮겨 정해진 영역만 보여 준다.
// 내 위치나 검색 결과로 옮길 때는 요청한 반경이 보이게 영역을 맞춘다(scale, #226-S2, #195-S11).
function boundsAround(
  center: PlaceCanvasProps["center"],
  scale = 1,
): MapBounds {
  const latitude = (STATIC_SPAN.latitude * scale) / 2;
  const longitude = (STATIC_SPAN.longitude * scale) / 2;
  return {
    minLatitude: center.latitude - latitude,
    maxLatitude: center.latitude + latitude,
    minLongitude: center.longitude - longitude,
    maxLongitude: center.longitude + longitude,
  };
}

export function StaticPlaceCanvas({
  center,
  places,
  areaNote,
  areaLoading,
  selectedId,
  onSelect,
  onClusterOpen,
  onBoundsChange,
  coveredBottom,
  focus,
  me,
}: PlaceCanvasProps) {
  // 보이는 중심. 이동 요청(검색 결과를 눌렀을 때, #195-S11)이 오면 그 지점으로 바꾼다. 렌더링 중에 바꿔야 그린 뒤의 효과들이 새 영역을 쓴다
  const [view, setView] = useState(focus?.point ?? center);
  const [seenToken, setSeenToken] = useState<number | null>(
    focus?.token ?? null,
  );
  // 영역의 배율. 내 위치·검색 결과의 반경 요청은 그 크기로 맞추고, 그 밖의 이동 요청은 지금 배율을 그대로 둔다
  const [scale, setScale] = useState(
    focus?.fitRadiusMeters ? staticSpanScale(focus.fitRadiusMeters) : 1,
  );
  if (focus && focus.token !== seenToken) {
    setSeenToken(focus.token);
    setView(focus.point);
    if (focus.fitRadiusMeters) setScale(staticSpanScale(focus.fitRadiusMeters));
  }
  const bounds = boundsAround(view, scale);
  const box = useRef<HTMLDivElement>(null);
  const shifter = useRef<HTMLDivElement>(null);
  const [viewport, setViewport] = useState({ width: 0, height: 0 });
  useEffect(() => {
    const stage = box.current;
    if (!stage) return;
    const measure = () => setViewport({ width: stage.clientWidth, height: stage.clientHeight });
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(stage);
    return () => observer.disconnect();
  }, []);
  const { width, height } = viewport;
  const placesById = new Map(places.map((place) => [place.id, place]));
  const pins = places.flatMap((place) => {
    const { x, y } = toViewportRatio(bounds, place);
    if (place.id !== selectedId && (x < 0 || x > 1 || y < 0 || y > 1)) return [];
    return [{ id: place.id, x: x * width, y: y * height, size: place.id === selectedId ? 52 : 34 }];
  });
  const groups = width && height ? clusterPins(pins, selectedId, viewport) : [];

  const focusAfterZoom = useRef<ClusterZoomFocus | null>(null);
  useLayoutEffect(() => {
    const pending = focusAfterZoom.current;
    if (!pending || !box.current) return;
    if (document.activeElement !== box.current) {
      focusAfterZoom.current = null;
      return;
    }
    if (!clusterZoomReady(pending, areaLoading)) return;
    focusAfterZoom.current = null;
    const target = groups.find((group) => group.ids.some((id) => pending.ids.includes(id)));
    if (!target) {
      box.current.focus();
      return;
    }
    const selector = target.ids.length === 1
      ? '[data-place-pin="' + CSS.escape(target.ids[0]) + '"]'
      : '[data-place-cluster="' + CSS.escape(clusterKey(target.ids)) + '"]';
    (box.current.querySelector<HTMLElement>(selector) ?? box.current).focus();
  });

  function activateCluster(ids: string[], keyboard: boolean) {
    const members = ids.flatMap((id) => placesById.get(id) ?? []);
    if (members.length < 2) return;
    const { point, latitudeSpan, longitudeSpan } = clusterCenter(members);
    const needed = Math.max(latitudeSpan / STATIC_SPAN.latitude, longitudeSpan / STATIC_SPAN.longitude) * 1.5;
    const nextScale = Math.max(0.04, scale / 2, needed);
    if ((!latitudeSpan && !longitudeSpan) || nextScale >= scale) {
      onClusterOpen({ places: members, note: areaNote });
      return;
    }
    if (keyboard) {
      box.current?.focus({ preventScroll: true });
      focusAfterZoom.current = { ids, sawLoading: false };
    }
    onSelect(null);
    setView(point);
    setScale(nextScale);
  }
  const searchFocus = focus?.resultBounds || (selectedId && focus?.fitRadiusMeters) ? focus : null;

  useLayoutEffect(() => {
    const stage = box.current;
    if (!stage || !searchFocus) return;
    const area = searchFocus.resultBounds;
    const radius = area ? Math.max(60, haversineMeters(searchFocus.point, {
      latitude: area.maxLatitude, longitude: area.maxLongitude,
    })) : searchFocus.fitRadiusMeters;
    if (!radius) return;
    const fit = () => {
      if (!stage.clientWidth || !stage.clientHeight) return;
      const next = staticSearchView(searchFocus.point, radius, stage.clientWidth, stage.clientHeight, coveredBottom?.() ?? 0);
      setView(next.center);
      setScale(next.scale);
    };
    fit();
    const observer = new ResizeObserver(fit);
    observer.observe(stage);
    const card = stage.parentElement?.querySelector('[aria-label="선택한 장소"]');
    if (card) observer.observe(card);
    return () => observer.disconnect();
  }, [searchFocus, coveredBottom]);
  useEffect(() => {
    onBoundsChange(boundsAround(view, scale));
    // 영역은 중심과 배율에서만 정해진다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view.latitude, view.longitude, scale]);

  // 장소를 고르면 카드가 지도 아래를 덮는다. 네이버 지도처럼 선택한 마커가 카드 뒤에 가려지면 바탕과 마커를 함께 위로 올린다.
  // 이 지도는 움직이지 않는 그림이라 카드가 덮은 높이보다 더 올리지 않는다(올린 만큼 생기는 빈자리가 카드 뒤에 숨는다).
  useEffect(() => {
    const element = shifter.current;
    const height = box.current?.clientHeight ?? 0;
    if (!element) return;
    const place = places.find((item) => item.id === selectedId);
    const covered = coveredBottom?.() ?? 0;
    let shift = 0;
    if (place && !searchFocus && height > 0) {
      const { y } = toViewportRatio(bounds, place);
      shift = markerShiftToVisible({ y: y * height, height, covered });
      if (shift > 0) shift = Math.min(shift, Math.max(covered - 8, 0));
    } else if (!place && me && height > 0) {
      // 내 위치의 점이 시트 뒤로 들어가지 않게 점을 보이는 영역의 가운데로 올린다(#317-S4). 올린 만큼 생기는 빈자리는 시트 뒤에 숨는다
      shift = Math.min(-visibleCenterOffset(height, covered), Math.max(covered - 8, 0));
    }
    element.style.transform = shift === 0 ? "" : `translateY(${-shift}px)`;
    // 장소를 고르거나 풀 때, 지도를 옮길 때, 시트가 커져 다시 맞추라는 요청이 올 때만 옮긴다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedId, view.latitude, view.longitude, scale, focus?.token, searchFocus]);

  return (
    <div
      ref={box}
      className={mapStyles.canvas + " " + mapStyles.staticMap}
      onClick={() => onSelect(null)}
      role="group"
      aria-label="예시 지도"
      tabIndex={-1}
    >
      <div ref={shifter} className={styles.shifter}>
        <StaticMapBackdrop />
        {me && <StaticMe mark={me} bounds={bounds} />}
        {groups.map((group) => {
          const key = clusterKey(group.ids);
          const id = selectedId !== null && group.ids.includes(selectedId) ? selectedId : group.ids[0];
          const place = placesById.get(id);
          if (!place) return null;
          if (group.ids.length > 1 && place.id !== selectedId) {
            return (
              <button key={key} type="button" className={styles.cluster}
                data-place-cluster={key}
                style={{ left: group.x, top: group.y }}
                aria-label={clusterLabel(group.ids.length)}
                onClick={(event) => {
                  event.stopPropagation();
                  activateCluster(group.ids, event.detail === 0);
                }}>
                {group.ids.length}
              </button>
            );
          }
          const { x, y } = toViewportRatio(bounds, place);
          const selected = place.id === selectedId;
          return (
            <button
              key={place.id}
              type="button"
              className={styles.marker}
              data-place-pin={place.id}
              style={{
                left: `${x * 100}%`,
                top: `${y * 100}%`,
                zIndex: selected ? 2 : 1,
              }}
              aria-label={`${place.name}, ${PLACE_STYLE[place.category].label}`}
              aria-pressed={selected}
              onClick={(event) => {
                event.stopPropagation();
                onSelect(place.id);
              }}
              dangerouslySetInnerHTML={{
                __html: placeMarkup(place.category, selected),
              }}
            />
          );
        })}
      </div>
    </div>
  );
}

// 내 위치의 점과 정확도 원(#226-S2). 원의 지름은 영역의 가로 길이(미터)에 대한 정확도의 두 배의 비율이다.
function StaticMe({
  mark,
  bounds,
}: {
  mark: NonNullable<PlaceCanvasProps["me"]>;
  bounds: MapBounds;
}) {
  const { x, y } = toViewportRatio(bounds, mark.point);
  const widthMeters =
    (bounds.maxLongitude - bounds.minLongitude) *
    111_320 *
    Math.cos((mark.point.latitude * Math.PI) / 180);
  const ring = Math.min(Math.max((mark.accuracy * 2) / widthMeters, 0.04), 1);
  const at = { left: `${x * 100}%`, top: `${y * 100}%` };
  return (
    <>
      <span
        className={styles.meRing}
        style={{ ...at, width: `${ring * 100}%` }}
        aria-hidden="true"
      />
      <span
        className={styles.meDot}
        style={at}
        role="img"
        aria-label="내 위치"
      />
    </>
  );
}
