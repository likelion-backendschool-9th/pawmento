"use client";
import { useEffect, useRef } from "react";
import {
  loadNaverMaps,
  type NaverCircle,
  type NaverMap,
  type NaverMapsApi,
  type NaverMarker,
} from "../utils/naverMaps";
import { placeRegionAnchorOverrides } from "../utils/placeRegionAnchorOverrides";
import { regionAnchor } from "../utils/regionAnchors";
import { layoutRegionLabels } from "../utils/regionLabels";
import { boundsAround } from "../utils/nearby";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import {
  clusterTargetZoom,
  clusterZoomReady,
  fitMargin,
  searchFitMargin,
  markerShiftToVisible,
  placeMapOptions,
  placeRegionLevel,
  visibleCenterOffset,
  regionCenterOffset,
  regionPlaceCenterShift,
  regionPlaceSheetInset,
  type ClusterZoomFocus,
  type PlaceCanvasProps,
} from "../utils/placeCanvas";
import { clusterCenter, clusterKey, clusterLabel, visiblePinGroups } from "../utils/placeCluster";
import placeStyles from "./PlacesScreen.module.css";
import styles from "./MapScreen.module.css";

// 같은 로그인 세션에서만 이전 지도 화면을 복원한다.
let lastCamera: { sessionGeneration: number; latitude: number; longitude: number; zoom: number } | undefined;

export function NaverPlaceCanvas({
  clientId,
  sessionGeneration,
  onUnavailable,
  center,
  regions,
  provinceLabels,
  onRegionSelect,
  selectedRegionCode,
  places,
  areaNote,
  areaLoading,
  selectedId,
  onSelect,
  onClusterOpen,
  onBoundsChange,
  coveredBottom,
  placeSheetSize,
  focus,
  me,
  searchArea,
}: PlaceCanvasProps & { clientId: string; sessionGeneration: number; onUnavailable: () => void }) {
  const element = useRef<HTMLDivElement>(null);
  const api = useRef<NaverMapsApi | null>(null);
  const map = useRef<NaverMap | null>(null);
  const markers = useRef<NaverMarker[]>([]);
  const areaMarker = useRef<NaverMarker | null>(null);
  // 내 위치의 점과 정확도 원(#226-S2)
  const meLayers = useRef<{ marker: NaverMarker; circle: NaverCircle } | null>(
    null,
  );
  // 이미 처리한 이동 요청. 지도가 아직 준비되지 않았을 때 온 요청은 지도가 만들어진 뒤에 처리한다
  const handledFocus = useRef<number | null>(null);
  // 콜백은 최신 값을 쓰되 지도는 다시 만들지 않는다.
  const latest = useRef({
    onSelect,
    onClusterOpen,
    onBoundsChange,
    onUnavailable,
    regions,
    provinceLabels,
    onRegionSelect,
    selectedRegionCode,
    places,
    areaNote,
    areaLoading,
    coveredBottom,
    placeSheetSize,
    selectedId,
    focus,
    me,
    searchArea,
  });
  useEffect(() => {
    latest.current = {
      onSelect,
      onClusterOpen,
      onBoundsChange,
      onUnavailable,
      regions,
      provinceLabels,
      onRegionSelect,
      selectedRegionCode,
      places,
      areaNote,
      areaLoading,
      coveredBottom,
      placeSheetSize,
      selectedId,
      focus,
      me,
      searchArea,
    };
  });

  const drawArea = () => {
    areaMarker.current?.setMap(null);
    areaMarker.current = null;
    const maps = api.current;
    const current = map.current;
    const area = latest.current.searchArea;
    if (!maps || !current || !area) return;
    const label = document.createElement("span");
    label.textContent = area.name;
    label.className = placeStyles.searchAreaMarker;
    if (area.type === "STATION") label.classList.add(placeStyles.stationSearchMarker);
    areaMarker.current = new maps.Marker({
      map: current,
      position: new maps.LatLng(area.latitude, area.longitude),
      clickable: false,
      zIndex: 100,
      icon: { content: label.outerHTML, anchor: new maps.Point(0, 12) },
    });
  };

  // 내 위치의 점과 정확도 원을 그린다. 지도 SDK가 늦게 떠도 지도를 만든 직후 같은 함수로 그린다
  const drawMe = () => {
    const maps = api.current;
    const current = map.current;
    if (!maps || !current) return;
    const mark = latest.current.me;
    const layers = meLayers.current;
    if (!mark) {
      layers?.marker.setMap(null);
      layers?.circle.setMap(null);
      meLayers.current = null;
      return;
    }
    const position = new maps.LatLng(mark.point.latitude, mark.point.longitude);
    if (layers) {
      layers.marker.setPosition(position);
      layers.circle.setCenter(position);
      layers.circle.setRadius(mark.accuracy);
      return;
    }
    const circle = new maps.Circle({
      map: current,
      center: position,
      radius: mark.accuracy,
      fillColor: "#385e46",
      fillOpacity: 0.12,
      strokeColor: "#385e46",
      strokeOpacity: 0.4,
      strokeWeight: 1,
      clickable: false,
    });
    const marker = new maps.Marker({
      map: current,
      position,
      clickable: false,
      zIndex: 0,
      icon: {
        content:
          '<span style="display:block;width:20px;height:20px;box-sizing:border-box;border-radius:50%;background:#385e46;border:3px solid #fff;box-shadow:0 0 0 1px rgba(0,0,0,.12),0 2px 8px rgba(0,0,0,.32)"></span>',
        // 둥근 점의 가운데가 좌표 위치다
        anchor: new maps.Point(10, 10),
      },
    });
    meLayers.current = { marker, circle };
  };

  // 검색 결과를 누르면 요청한 반경이 보이게 확대해 그 지점으로 옮긴다(#195-S11). 반경이 없는 이동은 확대 수준을 유지한다.
  // 이동 요청과 선택한 마커 위치를 지도에 맞춘다. 지도 SDK가 늦게 떠서 요청이 먼저 들어왔어도, 지도를 만든 직후 같은 함수로 적용한다
  const settleView = () => {
    const current = map.current;
    const maps = api.current;
    const box = element.current;
    if (!current || !maps || !box) return;
    const { focus: wanted, selectedId: chosen } = latest.current;
    const minZoom = placeMapOptions(latest.current.areaLoading === undefined).minZoom;
    if (current.getMinZoom() !== minZoom) {
      current.setOptions({ minZoom });
      if (current.getZoom() < minZoom) current.setZoom(minZoom, false);
    }
    if (wanted && handledFocus.current !== wanted.token) {
      handledFocus.current = wanted.token;
      if (wanted.regionZoom !== undefined || wanted.placeZoom !== undefined) {
        const zoom = wanted.regionZoom ?? Math.max(current.getZoom(), wanted.placeZoom ?? current.getZoom());
        const projection = current.getProjection();
        const point = new maps.LatLng(wanted.point.latitude, wanted.point.longitude);
        const pixel = projection.fromCoordToOffset(point);
        const offset = regionCenterOffset(current.getZoom(), zoom, box.clientHeight, latest.current.coveredBottom?.() ?? 0);
        const center = offset === 0 ? point : projection.fromOffsetToCoord(new maps.Point(pixel.x, pixel.y - offset));
        if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
          current.setZoom(zoom, false);
          current.setCenter(center);
        } else {
          current.morph(center, zoom);
        }
        return;
      } else if (wanted.fitRadiusMeters || wanted.resultBounds) {
        // 내 위치나 검색 결과로 옮길 때 요청한 반경이 보이게 맞춘다. 검색창·칩과 아래 시트·카드가 덮는 만큼 여백을 둔다(#226-S2, #195-S11).
        const area = wanted.resultBounds ?? boundsAround(wanted.point, wanted.fitRadiusMeters ?? 200);
        current.fitBounds(
          new maps.LatLngBounds(
            new maps.LatLng(area.minLatitude, area.minLongitude),
            new maps.LatLng(area.maxLatitude, area.maxLongitude),
          ),
          (chosen || wanted.resultBounds ? searchFitMargin : fitMargin)(box.clientHeight, latest.current.coveredBottom?.() ?? 0),
        );
      } else {
        current.setCenter(
          new maps.LatLng(wanted.point.latitude, wanted.point.longitude),
        );
        if (wanted.recenter) {
          // 시트가 커졌으면 점이 시트 뒤로 들어가지 않게, 점을 보이는 영역의 가운데로 올린다(중심을 그만큼 남쪽에 둔다)
          const stageHeight = box.clientHeight;
          const bounds = current.getBounds();
          const span = bounds.getNE().lat() - bounds.getSW().lat();
          const offset = visibleCenterOffset(stageHeight, latest.current.coveredBottom?.() ?? 0);
          if (stageHeight > 0 && span > 0 && offset !== 0) {
            current.setCenter(
              new maps.LatLng(
                wanted.point.latitude + (offset / stageHeight) * span,
                wanted.point.longitude,
              ),
            );
          }
        }
      }
    }
    if (!chosen || wanted?.fitRadiusMeters) return;
    const place = latest.current.places.find((item) => item.id === chosen);
    if (!place) return;
    const height = box.clientHeight;
    if (height <= 0) return;
    const bounds = current.getBounds();
    const north = bounds.getNE().lat();
    const span = north - bounds.getSW().lat();
    if (!(span > 0)) return;
    const shift = markerShiftToVisible({
      y: ((north - place.latitude) / span) * height,
      height,
      covered: latest.current.coveredBottom?.() ?? 0,
    });
    if (shift === 0) return;
    // 마커를 위로 옮기려면 지도의 중심을 그만큼 남쪽으로 옮긴다
    const middle = current.getCenter();
    current.setCenter(
      new maps.LatLng(middle.lat() - (shift / height) * span, middle.lng()),
    );
  };

  const focusAfterZoom = useRef<ClusterZoomFocus | null>(null);
  const redraw = useRef<(afterCameraChange?: boolean) => void>(() => {});
  useEffect(() => {
    redraw.current = (afterCameraChange) => {
      const maps = api.current;
      const current = map.current;
      const box = element.current;
      if (!maps || !current || !box) return;
      const { places: items, areaNote: note, selectedId: selected } = latest.current;
      const previousMarkers = markers.current;
      const regions = latest.current.regions;
      if (regions) {
        const province = latest.current.provinceLabels;
        const projection = current.getProjection();
        const center = projection.fromCoordToOffset(current.getCenter());
        const labels = layoutRegionLabels(regions.flatMap((region) => {
          const anchor = placeRegionAnchorOverrides.get(region.code) ?? regionAnchor(region);
          const fixed = new maps.LatLng(anchor.latitude, anchor.longitude);
          const fixedPixel = projection.fromCoordToOffset(fixed);
          const visible = Math.abs(fixedPixel.x - center.x) <= box.clientWidth / 2 &&
            Math.abs(fixedPixel.y - center.y) <= box.clientHeight / 2;
          // 시·도 이름표는 화면 밖에서 다른 좌표로 옮기지 않는다.
          if (!visible) return [];
          const position = fixed;
          return [{ region, position, ...projection.fromCoordToOffset(position) }];
        }), center, latest.current.selectedRegionCode, province);
        markers.current = labels.map(({ region, position }) => {
          const button = document.createElement("button");
          button.type = "button";
          button.className = styles.regionMarker;
          button.dataset.regionCode = region.code;
          button.dataset.regionLabel = province ? "province" : "name";
          const count = Object.values(region.counts).reduce((sum, value) => sum + value, 0);
          const number = document.createElement("span");
          number.className = styles.regionCount;
          number.textContent = String(count);
          button.setAttribute("aria-label", province ? `${region.name}, 지도 확대` : `${region.name} ${count}곳, 지도 확대`);
          if (!province) button.append(number);
          const name = document.createElement("span");
          name.className = province ? styles.provinceName : styles.regionName;
          name.textContent = region.name;
          button.append(name);
          button.onclick = (event) => {
            event.stopPropagation();
            let target = position;
            if (!province) {
              const zoom = current.getZoom();
              const targetZoom = 13;
              const scale = 2 ** (targetZoom - zoom);
              const label = projection.fromCoordToOffset(position);
              const representative = projection.fromCoordToOffset(
                new maps.LatLng(region.latitude, region.longitude),
              );
              const { clientWidth: width, clientHeight: height } = box;
              const covered = latest.current.coveredBottom?.() ?? 0;
              const offset = regionCenterOffset(zoom, targetZoom, height, covered);
              const shift = regionPlaceCenterShift({
                x: width / 2 + (representative.x - label.x) * scale,
                y: height / 2 + (representative.y - label.y + offset) * scale,
              }, width, height, regionPlaceSheetInset(height, covered, latest.current.placeSheetSize ?? "hidden"));
              if (shift.x || shift.y) {
                target = projection.fromOffsetToCoord(
                  new maps.Point(label.x + shift.x / scale, label.y + shift.y / scale),
                );
              }
            }
            latest.current.onRegionSelect?.({
              ...region, latitude: target.lat(), longitude: target.lng(),
            });
          };
          return new maps.Marker({
            map: current, position,
            icon: { content: button, anchor: new maps.Point(14, 22) },
          });
        });
        previousMarkers.forEach((marker) => marker.setMap(null));
        return;
      }
      const byId = new Map(items.map((place) => [place.id, place]));
      const projection = current.getProjection();
      // SDK 오프셋 원점이 달라져도 보이는 화면의 가운데를 기준으로 누름 영역을 계산한다.
      const width = box.clientWidth;
      const height = box.clientHeight;
      const centerOffset = projection.fromCoordToOffset(current.getCenter());
      const originX = centerOffset.x - width / 2;
      const originY = centerOffset.y - height / 2;
      const positions = new Map(items.map((place) => [
        place.id, new maps.LatLng(place.latitude, place.longitude),
      ]));
      const pins = items.map((place) => {
        const offset = projection.fromCoordToOffset(positions.get(place.id)!);
        const x = offset.x - originX;
        const y = offset.y - originY;
        return { id: place.id, x, y, size: place.id === selected ? 52 : 34 };
      });
      const pinById = new Map(pins.map((pin) => [pin.id, pin]));
      const viewport = { width, height };
      const worldOrigin = projection.fromCoordToOffset(new maps.LatLng(0, 0));
      const groups = latest.current.areaLoading === undefined
        ? visiblePinGroups(pins, selected, viewport)
        : visiblePinGroups(pins, selected, viewport, { x: worldOrigin.x - originX, y: worldOrigin.y - originY });
      const active = document.activeElement;
      const activeKey = active instanceof HTMLElement && box.contains(active)
        ? active.dataset.placeCluster : undefined;
      const activePin = active instanceof HTMLElement && box.contains(active)
        ? active.dataset.placePin : undefined;
      const pending = focusAfterZoom.current;
      let zoomIds: string[] | null = null;
      if (pending && active !== box) focusAfterZoom.current = null;
      else if (pending && (afterCameraChange || latest.current.areaLoading !== undefined) &&
        clusterZoomReady(pending, latest.current.areaLoading)) {
        zoomIds = pending.ids;
        focusAfterZoom.current = null;
      }
      const buttons = new Map<string, HTMLButtonElement>();
      markers.current = groups.map((group) => {
        const key = clusterKey(group.ids);
        const id = selected !== null && group.ids.includes(selected) ? selected : group.ids[0];
        const place = byId.get(id)!;
        const isSelected = id === selected;
        if (group.ids.length === 1 || isSelected) {
          const half = isSelected ? 26 : 17;
          const button = document.createElement("button");
          button.type = "button";
          button.dataset.placePin = id;
          button.setAttribute("aria-label", place.name + ", " + PLACE_STYLE[place.category].label);
          button.setAttribute("aria-pressed", String(isSelected));
          button.style.cssText = "display:block;padding:0;border:0;background:none;cursor:pointer";
          button.innerHTML = placeMarkup(place.category, isSelected);
          if (isSelected) {
            button.style.position = "relative";
            const name = document.createElement("span");
            name.className = placeStyles.selectedPinName;
            const text = document.createElement("span");
            text.textContent = place.name;
            name.append(text);
            name.setAttribute("aria-hidden", "true");
            name.style.setProperty("--selected-pin-color", PLACE_STYLE[place.category].color);
            button.append(name);
          }
          button.addEventListener("click", (event) => {
            event.stopPropagation();
            latest.current.onSelect(id);
          });
          buttons.set(key, button);
          return new maps.Marker({
            position: positions.get(id),
            map: current,
            zIndex: isSelected ? 2 : 1,
            icon: { content: button, anchor: new maps.Point(half, half) },
          });
        }
        const pixel = new maps.Point(group.x + originX, group.y + originY);
        const position = projection.fromOffsetToCoord(pixel);
        const button = document.createElement("button");
        button.type = "button";
        button.className = placeStyles.cluster;
        button.dataset.placeCluster = key;
        button.setAttribute("aria-label", clusterLabel(group.ids.length));
        button.textContent = String(group.ids.length);
        button.addEventListener("click", (event) => {
          event.stopPropagation();
          const members = group.ids.map((member) => byId.get(member)!);
          const { point } = clusterCenter(members);
          const zoom = current.getZoom();
          // 검색창·칩과 시트가 덮은 곳을 뺀, 실제로 보이는 영역에 맞춰 확대하고 그 가운데에 묶음을 둔다
          const covered = latest.current.coveredBottom?.() ?? 0;
          const margin = fitMargin(height, covered);
          const targetZoom = clusterTargetZoom(
            group.ids.map((member) => pinById.get(member)!), zoom, current.getMaxZoom(),
            { width: width - margin.left - margin.right, height: height - margin.top - margin.bottom },
          );
          if (targetZoom === null) {
            latest.current.onClusterOpen({ places: members, note });
            return;
          }
          if (event.detail === 0) {
            box.focus({ preventScroll: true });
            focusAfterZoom.current = { ids: group.ids, sawLoading: false };
          }
          latest.current.onSelect(null);
          const target = new maps.LatLng(point.latitude, point.longitude);
          const offset = regionCenterOffset(zoom, targetZoom, height, covered);
          const pixel = projection.fromCoordToOffset(target);
          const center = offset === 0 ? target : projection.fromOffsetToCoord(new maps.Point(pixel.x, pixel.y - offset));
          if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
            current.setZoom(targetZoom, false);
            current.setCenter(center);
          } else {
            current.morph(center, targetZoom);
          }
        });
        buttons.set(key, button);
        return new maps.Marker({
          position,
          map: current,
          zIndex: 1,
          icon: { content: button, anchor: new maps.Point(22, 22) },
        });
      });
      previousMarkers.forEach((marker) => marker.setMap(null));
      if (zoomIds) {
        const nextGroup = groups.find((group) => group.ids.some((id) => zoomIds.includes(id)));
        (nextGroup ? buttons.get(clusterKey(nextGroup.ids)) ?? box : box).focus();
      } else if (activeKey) {
        buttons.get(activeKey)?.focus();
      } else if (activePin) {
        const nextGroup = groups.find((group) => group.ids.includes(activePin));
        if (nextGroup) buttons.get(clusterKey(nextGroup.ids))?.focus();
      }
    };
  });

  useEffect(() => {
    let cancelled = false;
    const listeners: unknown[] = [];
    let observer: ResizeObserver | undefined;
    let frame = 0;
    // 등록하지 않은 주소에서 열면 SDK가 이 함수를 부른다
    window.navermap_authFailure = () => latest.current.onUnavailable();
    loadNaverMaps(clientId)
      .then((maps) => {
        if (cancelled || !element.current) return;
        const box = element.current;
        const stage = box.parentElement ?? box;
        api.current = maps;
        const saved = lastCamera?.sessionGeneration === sessionGeneration ? lastCamera : undefined;
        const start = saved ?? center;
        const options = placeMapOptions();
        const created = new maps.Map(box, {
          ...options,
          autoResize: false,
          center: new maps.LatLng(start.latitude, start.longitude),
          zoom: saved?.zoom ?? options.zoom,
        });
        let width = stage.clientWidth;
        let height = stage.clientHeight;
        observer = new ResizeObserver(() => {
          cancelAnimationFrame(frame);
          frame = requestAnimationFrame(() => {
            const nextWidth = stage.clientWidth;
            const nextHeight = stage.clientHeight;
            if (!nextWidth || !nextHeight || (nextWidth === width && nextHeight === height)) return;
            width = nextWidth;
            height = nextHeight;
            created.setSize(new maps.Size(width, height));
          });
        });
        observer.observe(stage);
        map.current = created;
        // 지도가 뜨기 전에 들어온 이동 요청이 있으면 지금 적용한다(이 효과는 한 번만 돈다)
        settleView();
        drawMe();
        drawArea();
        let settledZoom: number | undefined;
        const emitBounds = () => {
          const cameraCenter = created.getCenter();
          const zoom = created.getZoom();
          lastCamera = { sessionGeneration, latitude: cameraCenter.lat(), longitude: cameraCenter.lng(), zoom };
          const changesLayer = settledZoom !== undefined && latest.current.areaLoading !== undefined &&
            placeRegionLevel(settledZoom) !== placeRegionLevel(zoom);
          if (changesLayer) {
            // 단계가 바뀔 때만 이전 마커를 지운다. 검색 결과는 모든 배율에서 다시 묶는다.
            markers.current.forEach((marker) => marker.setMap(null));
            markers.current = [];
          } else {
            redraw.current(true);
          }
          settledZoom = zoom;
          const bounds = created.getBounds();
          const southWest = bounds.getSW();
          const northEast = bounds.getNE();
          latest.current.onBoundsChange({
            minLatitude: southWest.lat(),
            minLongitude: southWest.lng(),
            maxLatitude: northEast.lat(),
            maxLongitude: northEast.lng(),
          }, zoom);
        };
        // 지도를 움직이는 동안이 아니라 멈춘 뒤(idle)에 새 영역을 알린다(#172-S16)
        listeners.push(maps.Event.addListener(created, "idle", emitBounds));
        listeners.push(
          maps.Event.addListener(created, "click", () =>
            latest.current.onSelect(null),
          ),
        );
        emitBounds();
      })
      .catch(() => latest.current.onUnavailable());
    return () => {
      cancelled = true;
      observer?.disconnect();
      cancelAnimationFrame(frame);
      listeners.forEach((listener) =>
        api.current?.Event.removeListener(listener),
      );
      markers.current.forEach((marker) => marker.setMap(null));
      markers.current = [];
      meLayers.current?.marker.setMap(null);
      meLayers.current?.circle.setMap(null);
      meLayers.current = null;
      areaMarker.current?.setMap(null);
      areaMarker.current = null;
      map.current?.destroy();
      map.current = null;
    };
    // 지도는 한 번만 만든다. center는 처음 위치로만 쓴다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clientId, sessionGeneration]);

  useEffect(() => {
    redraw.current();
  }, [places, regions, provinceLabels, selectedRegionCode, selectedId, areaLoading]);

  // 장소를 고르면 카드가 지도 아래를 덮는다. 선택한 마커가 카드 뒤에 가려지거나 칩에 가려지면 보이는 영역 가운데로 옮긴다.
  // 두 일을 한 곳에서 해야, 옮긴 뒤의 영역으로 마커 위치를 잰다.
  const searchZoom = areaLoading === undefined;

  useEffect(() => {
    settleView();
  }, [selectedId, focus, searchZoom]);

  useEffect(() => {
    drawMe();
  }, [me]);

  useEffect(() => {
    drawArea();
  }, [searchArea]);

  return (
    <div
      ref={element}
      className={styles.canvas}
      role="application"
      aria-label="지도"
      tabIndex={-1}
    />
  );
}
