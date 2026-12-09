"use client";
import { useEffect, useRef } from "react";
import {
  loadNaverMaps,
  type NaverCircle,
  type NaverMap,
  type NaverMapsApi,
  type NaverMarker,
} from "../utils/naverMaps";
import { PIN_SIZE, SELECTED_PIN_SIZE, pinMarkup } from "../utils/pinMarkup";
import type { MapCanvasProps } from "../utils/mapCanvas";
import { DAILY_MEMORY_PINS_LABEL, MEMORY_MAP_TITLE } from "../utils/memoryMapTabs";
import styles from "./MapScreen.module.css";

export function NaverMapCanvas({
  clientId,
  onUnavailable,
  center,
  pins,
  selectedId,
  mode,
  onSelect,
  onBoundsChange,
  me = null,
}: MapCanvasProps & { clientId: string; onUnavailable: () => void }) {
  const element = useRef<HTMLDivElement>(null);
  const api = useRef<NaverMapsApi | null>(null);
  const map = useRef<NaverMap | null>(null);
  const markers = useRef<NaverMarker[]>([]);
  const meLayers = useRef<{ marker: NaverMarker; circle: NaverCircle } | null>(null);
  const movedTo = useRef<number | null>(null);
  const latestMe = useRef(me);
  // 콜백은 최신 값을 쓰되 지도는 다시 만들지 않는다.
  const latest = useRef({ onSelect, onBoundsChange, onUnavailable });
  useEffect(() => {
    latest.current = { onSelect, onBoundsChange, onUnavailable };
  });

  useEffect(() => {
    let cancelled = false;
    const listeners: unknown[] = [];
    // 등록하지 않은 주소에서 열면 SDK가 이 함수를 부른다
    window.navermap_authFailure = () => latest.current.onUnavailable();
    loadNaverMaps(clientId)
      .then((maps) => {
        if (cancelled || !element.current) return;
        api.current = maps;
        const created = new maps.Map(element.current, {
          center: new maps.LatLng(center.latitude, center.longitude),
          zoom: 14,
          zoomControl: false,
          scaleControl: false,
          mapDataControl: false,
        });
        map.current = created;
        const emitBounds = () => {
          const bounds = created.getBounds();
          const southWest = bounds.getSW();
          const northEast = bounds.getNE();
          latest.current.onBoundsChange({
            minLatitude: southWest.lat(),
            minLongitude: southWest.lng(),
            maxLatitude: northEast.lat(),
            maxLongitude: northEast.lng(),
          });
        };
        listeners.push(maps.Event.addListener(created, "idle", emitBounds));
        listeners.push(
          maps.Event.addListener(created, "click", () =>
            latest.current.onSelect(null),
          ),
        );
        emitBounds();
        showMe();
      })
      .catch(() => latest.current.onUnavailable());
    return () => {
      cancelled = true;
      listeners.forEach((listener) => api.current?.Event.removeListener(listener));
      markers.current.forEach((marker) => marker.setMap(null));
      markers.current = [];
      meLayers.current?.marker.setMap(null);
      meLayers.current?.circle.setMap(null);
      meLayers.current = null;
      movedTo.current = null;
      map.current?.destroy();
      map.current = null;
    };
    // 지도는 한 번만 만든다. center는 처음 위치로만 쓴다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clientId]);

  // 내 위치의 점과 정확도 원을 그리고, 새로 읽은 위치면 그 위치로 옮긴다. 지도 SDK가 늦게 떠도 지도를 만든 직후 같은 함수로 그린다
  function showMe() {
    const maps = api.current;
    const current = map.current;
    const mark = latestMe.current;
    if (!maps || !current || !mark) return;
    const position = new maps.LatLng(mark.point.latitude, mark.point.longitude);
    const layers = meLayers.current;
    if (layers) {
      layers.marker.setPosition(position);
      layers.circle.setCenter(position);
      layers.circle.setRadius(mark.accuracy);
    } else {
      const circle = new maps.Circle({
        map: current, center: position, radius: mark.accuracy, clickable: false,
        fillColor: "#7a6a9a", fillOpacity: 0.1, strokeColor: "#7a6a9a", strokeOpacity: 0.3, strokeWeight: 1,
      });
      const marker = new maps.Marker({
        map: current, position, clickable: false, zIndex: 0,
        icon: {
          content:
            '<span style="display:block;width:18px;height:18px;box-sizing:border-box;border-radius:50%;background:var(--brand-primary);border:3px solid #fff;box-shadow:0 0 0 1px rgba(0,0,0,.12),0 2px 8px rgba(0,0,0,.3)"></span>',
          // 둥근 점의 가운데가 좌표 위치다
          anchor: new maps.Point(9, 9),
        },
      });
      meLayers.current = { marker, circle };
    }
    if (movedTo.current === mark.token) return;
    movedTo.current = mark.token;
    // 동네가 보이는 확대 수준으로 옮긴다. 옮긴 뒤 idle에서 그 범위의 핀을 평소처럼 불러온다
    const zoom = Math.max(current.getZoom(), 15);
    if (window.matchMedia?.("(prefers-reduced-motion: reduce)").matches) {
      current.setZoom(zoom, false);
      current.setCenter(position);
    } else {
      current.morph(position, zoom);
    }
  }

  useEffect(() => {
    latestMe.current = me;
    showMe();
    // showMe는 ref만 읽는다. 새로 읽은 위치(me)가 바뀔 때만 다시 그린다
  }, [me]);

  useEffect(() => {
    const maps = api.current;
    const current = map.current;
    if (!maps || !current) return;
    markers.current.forEach((marker) => marker.setMap(null));
    markers.current = pins.map((pin) => {
      const selected = pin.diaryId === selectedId;
      const marker = new maps.Marker({
        position: new maps.LatLng(pin.latitude, pin.longitude),
        map: current,
        zIndex: selected ? 2 : 1,
        icon: {
          content: pinMarkup(mode, selected),
          anchor: new maps.Point((selected ? SELECTED_PIN_SIZE : PIN_SIZE).width / 2, (selected ? SELECTED_PIN_SIZE : PIN_SIZE).height),
        },
      });
      maps.Event.addListener(marker, "click", () =>
        latest.current.onSelect(pin.diaryId),
      );
      return marker;
    });
  }, [pins, selectedId, mode]);

  return (
    <div
      ref={element}
      className={styles.canvas}
      role="application"
      aria-label={mode === "GARDEN" ? MEMORY_MAP_TITLE : DAILY_MEMORY_PINS_LABEL}
    />
  );
}
