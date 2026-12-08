"use client";
import { useEffect, useRef, useState } from "react";
import { loadNaverMaps, type NaverMap, type NaverMapsApi, type NaverMarker, type NaverPolyline } from "../utils/naverMaps";
import { DEFAULT_MAP_CENTER } from "../utils/mapCanvas";
import { routeMarks, routeSegments } from "@/features/map/utils/walkRoutes";
import type { WalkRoutesCanvasProps } from "../utils/walkRoutesCanvas";
import { createNaverWalkActivityPins } from "./naverWalkActivityPins";
import styles from "./WalkHistory.module.css";

const TAG = `<span class="${styles.mapTag}">중단</span>`;
const START = `<span class="${styles.mapStart}"></span>`;
// 기록 상세 지도에서 경로와 핀이 테두리에 닿지 않도록 여백을 둔다.
const FIT_MARGIN = { top: 36, right: 30, bottom: 28, left: 30 };

export function NaverWalkRoutesCanvas({
  clientId,
  onUnavailable,
  walks,
  activities,
  selectedId,
  onSelect,
}: WalkRoutesCanvasProps & { clientId: string; onUnavailable: () => void }) {
  const element = useRef<HTMLDivElement>(null);
  const api = useRef<NaverMapsApi | null>(null);
  const map = useRef<NaverMap | null>(null);
  const shapes = useRef<(NaverPolyline | NaverMarker)[]>([]);
  const [ready, setReady] = useState(false);
  const latest = useRef({ onSelect, onUnavailable });
  useEffect(() => {
    latest.current = { onSelect, onUnavailable };
  });

  useEffect(() => {
    let cancelled = false;
    window.navermap_authFailure = () => latest.current.onUnavailable();
    loadNaverMaps(clientId)
      .then((maps) => {
        if (cancelled || !element.current) return;
        api.current = maps;
        map.current = new maps.Map(element.current, {
          center: new maps.LatLng(DEFAULT_MAP_CENTER.latitude, DEFAULT_MAP_CENTER.longitude),
          zoom: 15,
          zoomControl: false,
          scaleControl: false,
          mapDataControl: false,
        });
        setReady(true);
      })
      .catch(() => latest.current.onUnavailable());
    return () => {
      cancelled = true;
      setReady(false);
      shapes.current.forEach((shape) => shape.setMap(null));
      shapes.current = [];
      map.current?.destroy();
      map.current = null;
    };
  }, [clientId]);

  // 날짜나 선택이 바뀌면 경로를 다시 그리고, 그날의 경로가 한눈에 들어오게 맞춘다.
  useEffect(() => {
    const maps = api.current;
    const current = map.current;
    if (!ready || !maps || !current || !element.current) return;
    const colors = getComputedStyle(element.current);
    shapes.current.forEach((shape) => shape.setMap(null));
    shapes.current = [];
    let bounds: ReturnType<NaverMapsApi["LatLngBounds"]["prototype"]["extend"]> | null = null;
    walks.forEach((walk) => {
      if (walk.points.length === 0) return;
      const path = walk.points.map((p) => new maps.LatLng(p.latitude, p.longitude));
      const marks = routeMarks(walk.status);
      const paused = marks.pausedTag;
      const active = selectedId === null || walk.walkId === selectedId;
      routeSegments(walk.points).forEach(({ points: segment, gap }) => {
        const segmentPath = segment.map((p) => new maps.LatLng(p.latitude, p.longitude));
        if (active && !gap) shapes.current.push(new maps.Polyline({
          map: current, path: segmentPath,
          strokeColor: colors.getPropertyValue("--walk-route-casing").trim(),
          strokeWeight: 10, strokeOpacity: 1, strokeLineCap: "round", strokeLineJoin: "round", zIndex: 2,
        }));
        const line = new maps.Polyline({
          map: current,
          path: segmentPath,
          strokeColor: paused ? "#bf8a5b" : colors.getPropertyValue("--walk-route-ink").trim(),
          zIndex: active ? 3 : 1,
          strokeWeight: paused ? 4 : 5,
          strokeOpacity: active ? (gap ? 0.65 : 1) : 0.4,
          strokeStyle: gap ? "shortdot" : "solid",
          strokeLineCap: "round",
          strokeLineJoin: "round",
          clickable: true,
        });
        maps.Event.addListener(line, "click", () => latest.current.onSelect(walk.walkId));
        shapes.current.push(line);
      });
      // 예시 지도와 같은 표시: 끝났거나 진행 중이면 출발점, 중단되면 "중단" 표시. 점이 하나뿐인 산책도 출발점은 그린다.
      if (marks.startDot) {
        shapes.current.push(
          new maps.Marker({
            map: current,
            position: path[0],
            icon: { content: START, anchor: new maps.Point(9, 9) },
          }),
        );
      }
      if (paused) {
        shapes.current.push(
          new maps.Marker({
            map: current,
            position: path[path.length - 1],
            icon: { content: TAG, anchor: new maps.Point(-6, 14) },
          }),
        );
      }
      path.forEach((point) => {
        bounds = bounds ? bounds.extend(point) : new maps.LatLngBounds(point, point);
      });
    });
    for (const { point } of activities) {
      const position = new maps.LatLng(point.latitude, point.longitude);
      bounds = bounds ? bounds.extend(position) : new maps.LatLngBounds(position, position);
    }
    shapes.current.push(...createNaverWalkActivityPins(maps, current, activities));
    if (bounds) current.fitBounds(bounds, FIT_MARGIN);
  }, [ready, walks, selectedId, activities]);

  return <div ref={element} className={styles.canvas} role="application" aria-label="산책 길 지도" />;
}
