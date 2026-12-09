"use client";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { PageHeading } from "@/features/shell/components/WorkspaceUi";
import type { MapBounds, MapPoint } from "@/features/map/types/MapBounds";
import {
  PLACE_CATEGORIES,
  type Place,
  type PlaceCategory,
  type PlaceList,
} from "@/features/map/types/Place";
import { clusterQueryBounds, containsPoint, coversBounds } from "../utils/mapBounds";
import { placeRegionAnchorOverrides } from "../utils/placeRegionAnchorOverrides";
import { regionAnchor } from "../utils/regionAnchors";
import { startAreaRegionRequest } from "../utils/areaRegionRequest";
import type { PlaceHit, SearchArea, PlaceRegion, PlaceRegionList, RegionLevel } from "../types/Place";
import { startAreaPlaceRequest, type AreaPlaceOutcome } from "../utils/areaPlaceRequest";
import { DEFAULT_MAP_CENTER } from "../utils/mapCanvas";
import { withPinned } from "../utils/placeSearchSelection";
import { clusterKey } from "../utils/placeCluster";
import { countByCategory, toggleCategory } from "../utils/placeCounts";
import {
  dataAsOfLabel,
  open24hLabel,
  openingLine,
  phoneHref,
  sourceLine,
} from "../utils/placeCard";
import { PlaceAddressResolver } from "../utils/placeAddress";
import { PLACE_OVERVIEW_CENTER, placeRegionLevel, retainAreaPins, shouldRecenterOnGrow, type PlaceClusterSelection, type PlaceFocus } from "../utils/placeCanvas";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import { usePlaceSearch } from "../hooks/usePlaceSearch";
import { useRecentSearches } from "../hooks/useRecentSearches";
import { confirmedSearchAreas, confirmedSearchPlaces, confirmedSearchSheet, searchCanvasPlaces, searchFocusTarget } from "../utils/placeSearchSession";
import { clusterCenter } from "../utils/placeCluster";
import { useMyLocation } from "../hooks/useMyLocation";
import { myLocationReference, NEARBY_FIT_METERS, SEARCH_RESULT_FIT_METERS, type NearbyReference } from "../utils/nearby";
import { distanceLabel } from "../utils/placeDistance";
import { distanceBetween } from "../utils/walk";
import { areaSheetView, nearbySheetResult, sheetCount } from "../utils/nearbyView";
import {
  firstSheetSize,
  preferenceAfterChange,
  preferenceInEffect,
  readSheetPreference,
  reopenButtonLabel,
  sheetSizeAfterFix,
  toggledSheetSize,
  writeSheetPreference,
  type PreferenceStorage,
  type SheetPreference,
  type SheetSize,
} from "../utils/sheetState";
import { LocationNotice } from "./LocationNotice";
import { MyLocationButton } from "./MyLocationButton";
import { reportNearMe } from "../utils/nearMeUsage";
import { NearbySheet } from "./NearbySheet";
import { NaverPlaceCanvas } from "./NaverPlaceCanvas";
import { StaticPlaceCanvas } from "./StaticPlaceCanvas";
import { PlaceSearchPanel } from "./PlaceSearchPanel";
import mapStyles from "./MapScreen.module.css";
import styles from "./PlacesScreen.module.css";

const REQUEST_DELAY_MS = 250;
const NO_AREA_PLACES: Place[] = [];

type AreaResponse = {
  bounds: MapBounds;
  categories: PlaceCategory[];
  attempt: number;
  level: RegionLevel | null;
} & AreaPlaceOutcome;

// 정보 지도: 지도에서 병원·미용·보호센터를 보고 종류 칩으로 켜고 끈다(#172-S16, S18).
// 지도를 옮기거나 확대·축소해서 멈춘 뒤에만 새 영역을 조회한다. 움직이는 동안에는 부르지 않는다.
// 지도 아래에서 시트·버튼 묶음(.dock)이 비워 두는 높이(px). 네이버 로고와 저작권 표기를 가리지 않으려는 여백이다(PlacesScreen.module.css의 .dock bottom과 같다)

// 보임·숨김을 기억하는 이 기기의 브라우저 저장소. 쓸 수 없으면 null이고 화면은 기억 없이 동작한다(#317-S6)
function browserStorage(): PreferenceStorage | null {
  try {
    return typeof window === "undefined" ? null : window.localStorage;
  } catch {
    return null;
  }
}

export function PlacesScreen() {
  const { dependencies, state, sessionGeneration } = useApp();
  // 정원 모드의 반려동물을 보고 있으면 지도 바탕도 정원 색으로 보인다(MapScreen과 같다)
  const mode = state.pets.find((pet) => pet.id === state.selectedPetId)?.mode;
  // Client ID는 공개되는 값이다. 빌드할 때 번들에 들어간다.
  const clientId = process.env.NEXT_PUBLIC_NAVER_MAP_CLIENT_ID ?? "";
  const [naverFailed, setNaverFailed] = useState(false);
  const [bounds, setBounds] = useState<MapBounds | null>(null);
  const [categories, setCategories] = useState<PlaceCategory[]>([
    ...PLACE_CATEGORIES,
  ]);
  const [areaResponse, setAreaResponse] = useState<AreaResponse | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [cluster, setCluster] = useState<PlaceClusterSelection | null>(null);
  const [clusterSize, setClusterSize] = useState<"small" | "half" | "full">("half");
  // 주소 복사 결과. 어느 장소에서 한 것인지 함께 두어, 다른 장소를 고르거나 닫으면 처음 모습으로 돌아간다
  const [copyResult, setCopyResult] = useState<{
    id: string;
    status: "done" | "failed";
  } | null>(null);
  const [attempt, setAttempt] = useState(0);
  const focusSequence = useRef(0);
  // 장소 검색 화면(#195). 열 때의 지도 중심을 거리 계산에 쓴다. 닫으면 처음 누른 검색창으로 초점이 돌아간다.
  const [searchOpen, setSearchOpen] = useState(false);
  const search = usePlaceSearch();
  const [confirmed, setConfirmed] = useState<string | null>(null);
  const [searchSize, setSearchSize] = useState<"small" | "half" | "full">("half");
  const searchReturn = useRef<{ id: string; source: "row" | "pin" | "input" } | null>(null);
  const framed = useRef<string | null>(null);
  const [searchCenter, setSearchCenter] = useState<MapPoint | null>(null);
  const searchBeforeEdit = useRef<string | null>(null);
  const searchBar = useRef<HTMLButtonElement>(null);
  // 검색 결과로 고른 장소와 그때의 검색어(#195-S11). 고른 장소는 영역 조회 결과에 없어도(영역 밖, 종류 칩이 꺼짐) 지도에 그리고 카드를 연다.
  // 선택을 풀거나(카드 닫기, 지도의 빈 곳, 다른 장소, ✕) 하면 함께 지운다.
  const [pinned, setPinned] = useState<Place | null>(null);
  const [searchSelection, setSearchSelection] = useState<PlaceHit | null>(null);
  const [searchText, setSearchText] = useState("");
  const [searchArea, setSearchArea] = useState<SearchArea | null>(null);
  const [focus, setFocus] = useState<PlaceFocus | null>(null);
  // 상세의 장소는 영역 응답과 별도로 보관해 종류 선택 중에도 카드를 유지한다.
  // 거리의 기준(#226-S9, #317-S4). 가장 최근에 정한 지점이다(지금은 내 위치). 목록은 늘 지도 영역의 "이 지역 장소" 하나이고,
  // 기준을 알면 줄마다 거리가 붙고 가까운 순이다. 기준이 없으면 시트 없이 지도만 보이고, "이 지역 장소 보기"를 누르면 열린다(#317-S3).
  const [reference, setReference] = useState<NearbyReference | null>(null);
  // 시트의 크기(숨김·작게·절반). 처음에는 숨김이다. sizeRef는 위치를 읽은 순간의 값을 읽는 데 쓴다
  // 처음 크기는 테스트하는 규칙(firstSheetSize)과 같은 값이다(#317-S3)
  const [sheetSize, setSheetSizeState] = useState<SheetSize>(() => firstSheetSize(false, null));
  const sheetSizeRef = useRef<SheetSize>(firstSheetSize(false, null));
  // 이 화면에서 사용자가 직접 숨기거나 연 선택. 저장소에 쓰지 못해도 첫 위치를 읽은 뒤까지 지킨다
  const sessionChoice = useRef<SheetPreference>(null);
  const hadReference = useRef(false);
  // 시트를 한 번이라도 열었는가. 열기 전이고 내 위치도 없으면 "이 지역 장소 보기", 연 뒤 숨기거나 내 위치가 있으면 "이 지역 장소 N곳"이다(#317-S3, S4, S6)
  const [opened, setOpened] = useState(false);
  const sheetFocus = useRef<"reopen" | "sheet" | null>(null);
  const reopenButton = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const target = sheetFocus.current;
    sheetFocus.current = null;
    if (target === "reopen") reopenButton.current?.focus();
    if (target === "sheet") {
      document.querySelector<HTMLElement>("[data-nearby-sheet] button[aria-expanded]")?.focus();
    }
  }, [sheetSize]);
  // 크기를 바꾼다. 사용자가 숨기거나 열었으면 그 선택을 이 기기에 기억한다(#317-S6)
  function changeSheetSize(next: SheetSize) {
    const previous = sheetSizeRef.current;
    const remembered = preferenceAfterChange(next, previous);
    // 숨기면 다시 여는 버튼으로, 숨은 것을 열면 시트로 초점을 보낸다(#317-S9)
    sheetFocus.current = next === "hidden" ? "reopen" : previous === "hidden" ? "sheet" : null;
    sheetSizeRef.current = next;
    setSheetSizeState(next);
    if (next !== "hidden") setOpened(true);
    if (remembered) {
      sessionChoice.current = remembered;
      writeSheetPreference(browserStorage(), remembered);
    }
  }
  // 내 위치를 읽으면 지도를 그 위치로 옮기고(500m 반경이 보이게) 이전 선택과 검색어를 풀고, 그 위치를 기준으로 삼는다(#226-S2, S9).
  // 시트는 이미 열려 있으면 그 크기를 그대로 두고, 숨겨 있으면 이 화면의 첫 기준일 때만 기억을 따른다(#317-S4). "내 위치"는 목록을 여닫는 버튼이 아니다
  const my = useMyLocation((fix) => {
    // 내 위치를 읽은 순간 위치정보 확인자료용으로 따로 알린다. 손으로 옮긴 영역은 기록하지 않는다(#510 계획 Q1, #857 리뷰)
    void reportNearMe(dependencies.places, fix.point);
    setPinned(null);
    setSearchText("");
    setSelectedId(null);
    setReference(myLocationReference(fix.point));
    const next = sheetSizeAfterFix({
      size: sheetSizeRef.current,
      hadReference: hadReference.current,
      preference: preferenceInEffect(sessionChoice.current, readSheetPreference(browserStorage())),
    });
    hadReference.current = true;
    // 위치를 읽어서 시트가 처음 열리는 것은 사용자가 고른 보임이 아니라 규칙이므로 기억을 바꾸지 않는다
    sheetSizeRef.current = next;
    setSheetSizeState(next);
    if (next !== "hidden") setOpened(true);
    setFocus({ point: fix.point, token: ++focusSequence.current, fitRadiusMeters: NEARBY_FIT_METERS });
  });
  // 목록의 장소를 누르면 지도가 그 장소로 옮겨 가고 마커가 선택되며 카드가 열린다. 거리의 기준은 그대로고, 목록은 옮겨 간 지도 영역의 장소로 다시 보인다(#226-S8)
  function chooseNearby(place: Place) {
    listReturn.current = place.id;
    setSearchSelection(null);
    setPinned(place);
    setSearchText("");
    setSelectedId(place.id);
    setFocus({ point: place, token: ++focusSequence.current, placeZoom: 17, fitRadiusMeters: SEARCH_RESULT_FIT_METERS });
  }
  // 검색 화면의 "내 위치 주변 보기": 검색 화면을 닫고 "내 위치" 동작(#226-S1)을 시작한다
  function startNearby() {
    clearSearch();
    void my.press();
  }
  function openSearch() {
    searchReturn.current = null;
    setPinned(null);
    setSelectedId(null);
    setFocus(null);
    if (!confirmed) setSearchCenter(
      bounds
        ? {
            latitude: (bounds.minLatitude + bounds.maxLatitude) / 2,
            longitude: (bounds.minLongitude + bounds.maxLongitude) / 2,
          }
        : null,
    );
    searchBeforeEdit.current = confirmed;
    setConfirmed(null);
    setSearchOpen(true);
  }
  function closeSearch() {
    const previous = searchBeforeEdit.current;
    searchBeforeEdit.current = null;
    search.reset();
    if (previous) search.confirm(previous, searchCenter ? { center: searchCenter } : {});
    setSearchOpen(false);
    setConfirmed(previous);
    setSearchText(previous ?? searchArea?.name ?? "");
    setTimeout(() => searchBar.current?.focus(), 0);
  }
  // 결과를 누르면 검색 화면을 닫고, 그 장소로 지도를 옮기고, 마커를 고르고 카드를 연다. 검색창에는 검색어가 남는다(#195-S11)
  function chooseResult(place: PlaceHit, text: string, source: "row" | "pin" | "input") {
    setSearchSelection(place);
    searchReturn.current = { id: place.id, source };
    // 검색으로 장소를 바꾸면 이전에 목록에서 열었다는 기억은 버린다(이 카드를 닫을 때 이전 목록 행으로 초점이 가지 않게)
    listReturn.current = null;
    setSearchOpen(false);
    setPinned(place);
    setSearchText(text);
    setSelectedId(place.id);
    setFocus({ point: { latitude: place.latitude, longitude: place.longitude }, token: ++focusSequence.current, fitRadiusMeters: SEARCH_RESULT_FIT_METERS });
  }
  // 지도의 마커·빈 곳을 눌러 선택이 바뀌면, 검색으로 고른 장소가 아닌 한 검색어를 지운다.
  // 아직 실행되지 않은 이동 요청(지도 SDK가 늦게 뜬 경우)도 함께 지워, 풀어 버린 장소로 지도가 가지 않게 한다
  const { add: rememberAreaSearch } = useRecentSearches();

  function selectSearchArea(area: SearchArea) {
    rememberAreaSearch(area.type === "REGION" ? area.description : area.name);
    clearSearch();
    searchBeforeEdit.current = null;
    setSearchArea(area);
    setSearchText(area.name);
    setFocus({ point: area, token: ++focusSequence.current, fitRadiusMeters: SEARCH_RESULT_FIT_METERS });
  }

  function confirmSearch(text: string, place?: PlaceHit) {
    setSearchArea(null);
    searchBeforeEdit.current = null;
    framed.current = place ? text : null;
    setCluster(null);
    setSearchSize("half");
    setConfirmed(text);
    setSearchText(text);
    setSearchOpen(false);
    if (place) chooseResult(place, text, "input");
    else requestAnimationFrame(() =>
      document.querySelector<HTMLElement>('[data-nearby-sheet][tabindex="-1"]')?.focus({ preventScroll: true }),
    );
  }

  function selectOnMap(id: string | null) {
    if (confirmed) {
      const place = confirmedPlaces.find((item) => item.id === id);
      if (place) chooseResult(place, confirmed, "pin");
      else if (id === null) {
        setSelectedId(null);
        setPinned(null);
        setFocus(null);
      }
      return;
    }
    if (id !== null && id === pinned?.id) return;
    const place = canvasPlaces.find((item) => item.id === id) ?? null;
    setSearchSelection(null);
    setPinned(place);
    setSearchText("");
    setFocus(null);
    // 지도에서 다른 장소를 고르면 이전 목록 행으로 초점을 돌리지 않는다.
    if (id !== null) listReturn.current = null;
    setSelectedId(place?.id ?? null);
  }
  // 검색창의 ✕: 선택과 검색어를 함께 푼다. 종류 칩과 지도는 그대로다
  function clearSearch() {
    setSearchArea(null);
    search.reset();
    setConfirmed(null);
    setSearchOpen(false);
    setCluster(null);
    searchReturn.current = null;
    setPinned(null);
    setSearchText("");
    setFocus(null);
    setSelectedId(null);
    setTimeout(() => searchBar.current?.focus(), 0);
  }

  const [zoom, setZoom] = useState<number | null>(null);
  const [regionResponse, setRegionResponse] = useState<{
    bounds: MapBounds; categories: readonly PlaceCategory[]; level: RegionLevel; result: PlaceRegionList;
  } | null>(null);
  const [clusterArea, setClusterArea] = useState<{
    bounds: MapBounds;
    categories: readonly PlaceCategory[];
    zoom: number;
    attempt: number;
    result: PlaceList | null;
  } | null>(null);
  const [districtTotals, setDistrictTotals] = useState<{
    repository: typeof dependencies.places;
    categories: readonly PlaceCategory[];
    attempt: number;
    result: PlaceRegionList;
  } | null>(null);
  const [selectedRegionCode, setSelectedRegionCode] = useState<string>();
  const level = !confirmed && zoom !== null ? placeRegionLevel(zoom) : null;
  const cachedDistricts = districtTotals;
  const stableDistricts = level === "DISTRICT" && cachedDistricts?.repository === dependencies.places &&
    cachedDistricts.categories === categories && cachedDistricts.attempt === attempt
    ? cachedDistricts.result
    : null;
  const regionCandidates = stableDistricts ?? (regionResponse?.bounds === bounds &&
    regionResponse.categories === categories && regionResponse.level === level ? regionResponse.result : null);
  const regionLabelsOutsideView = Boolean(regionCandidates && bounds &&
    !regionCandidates.regions.some((region) => containsPoint(
      bounds, placeRegionAnchorOverrides.get(region.code) ?? regionAnchor(region),
    )));
  const regions = regionLabelsOutsideView ? null : regionCandidates;
  const nothingChosen = categories.length === 0;
  // 목록과 개수는 현재 영역과 종류의 응답만 사용한다.
  const currentArea = areaResponse?.bounds === bounds &&
    areaResponse?.categories === categories && areaResponse.attempt === attempt
    ? areaResponse
    : null;
  const result = currentArea?.result ?? null;
  const error = currentArea?.error ?? "";
  const loading = !nothingChosen && currentArea === null && regions === null;

  // 같은 단계에서 지도를 옮길 때만 이전 지역 이름표를 유지한다.
  const visibleRegions = regions ?? (!regionLabelsOutsideView && loading && level !== null && regionResponse?.level === level &&
    regionResponse.categories === categories
    ? regionResponse.result
    : null);
  const visibleRegionLevel = visibleRegions ? level : null;
  const waitingForRegions = !confirmed && loading && (
    (zoom === null && Boolean(clientId) && !naverFailed) ||
    (level !== null && !regionLabelsOutsideView && areaResponse?.level !== level)
  );
  const previousLevel = regionResponse ? regionResponse.level : areaResponse?.level;
  const loadingRegionTransition = !confirmed && loading && previousLevel !== undefined && previousLevel !== level;
  const limitedWidePins = level !== null && !visibleRegions && Boolean((loading && areaResponse?.categories === categories ? areaResponse.result : result)?.truncated);

  useEffect(() => {
    if (!bounds || nothingChosen || (stableDistricts && !regionLabelsOutsideView)) return;
    const acceptPlaces = (outcome: AreaPlaceOutcome) => {
      if (!regionLabelsOutsideView) setRegionResponse(null);
      setAreaResponse({ bounds, categories, attempt, level, ...outcome });
    };
    let cancel: (() => void) | undefined;
    let active = true;
    const timer = setTimeout(() => {
      if (regionLabelsOutsideView) {
        cancel = startAreaPlaceRequest(dependencies.places, bounds, categories, acceptPlaces);
        return;
      }
      if (level === "DISTRICT" && dependencies.places.listRegions) {
        const controller = new AbortController();
        cancel = () => controller.abort();
        // 집계는 국내 행정구역 전체 기준으로 고정하며, 보이는 이름표만 캔버스가 그린다.
        const country = { minLatitude: 32, minLongitude: 124, maxLatitude: 39.5, maxLongitude: 132 };
        void dependencies.places.listRegions(country, categories, level, controller.signal).then((result) => {
          if (!active) return;
          setDistrictTotals({ repository: dependencies.places, categories, attempt, result });
          setAreaResponse(null);
          setRegionResponse({ bounds, categories, level, result });
        }).catch(() => {
          if (active) cancel = startAreaPlaceRequest(dependencies.places, bounds, categories, acceptPlaces);
        });
        return;
      }
      if (!level) {
        cancel = startAreaPlaceRequest(dependencies.places, bounds, categories, acceptPlaces);
        return;
      }
      cancel = startAreaRegionRequest(dependencies.places, bounds, categories, level, (outcome) => {
        if (outcome.mode === "regions") {
          setAreaResponse(null);
          setRegionResponse({ bounds, categories, level, result: outcome.result });
        } else {
          acceptPlaces(outcome.mode === "pins" ? { result: outcome.result } : { error: outcome.message });
        }
      });
    }, REQUEST_DELAY_MS);
    return () => {
      active = false;
      clearTimeout(timer);
      cancel?.();
    };
  }, [bounds, categories, dependencies.places, attempt, nothingChosen, level, stableDistricts, regionLabelsOutsideView]);

  const matchingClusterArea = clusterArea?.categories === categories &&
    clusterArea.zoom === zoom && clusterArea.attempt === attempt ? clusterArea : null;
  const coveredClusterArea = bounds && matchingClusterArea && coversBounds(matchingClusterArea.bounds, bounds)
    ? matchingClusterArea
    : null;
  const clusterMapEnabled = Boolean(clientId) && !naverFailed && !confirmed && level === null &&
    zoom !== null && !nothingChosen;
  useEffect(() => {
    if (!clusterMapEnabled || coveredClusterArea || !bounds || zoom === null) return;
    const area = clusterQueryBounds(bounds);
    let cancel: (() => void) | undefined;
    const timer = setTimeout(() => {
      cancel = startAreaPlaceRequest(dependencies.places, area, categories, (outcome) => {
        const result = outcome.result && !outcome.result.truncated ? outcome.result : null;
        setClusterArea({ bounds: area, categories, zoom, attempt, result });
      });
    }, REQUEST_DELAY_MS);
    return () => {
      clearTimeout(timer);
      cancel?.();
    };
  }, [attempt, bounds, categories, clusterMapEnabled, coveredClusterArea, dependencies.places, zoom]);

  function pickSheetCategory(category: PlaceCategory | "all") {
    setCategories((current) => {
      if (category === "all") {
        return current.length === PLACE_CATEGORIES.length ? current : [...PLACE_CATEGORIES];
      }
      return current.length === 1 && current[0] === category ? current : [category];
    });
  }

  // 지금 지도 영역. 시트가 커질 때 내 위치 점이 영역 안에 있는지 보는 데 쓴다(#317-S4)
  const boundsRef = useRef<MapBounds | null>(null);
  const onBoundsChange = useCallback((next: MapBounds, settledZoom?: number) => {
    setZoom(settledZoom ?? null);
    boundsRef.current = next;
    setBounds((previous) =>
      previous &&
      previous.minLatitude === next.minLatitude &&
      previous.minLongitude === next.minLongitude &&
      previous.maxLatitude === next.maxLatitude &&
      previous.maxLongitude === next.maxLongitude
        ? previous
        : next,
    );
  }, []);
  const places = result?.places ?? NO_AREA_PLACES;
  // 새 영역을 조회하는 동안 현재 화면과 겹치는 핀만 유지한다.
  const previousResult = loading && areaResponse?.categories === categories ? areaResponse.result : null;
  const mapPlaces = useMemo(
    () => loading
      ? retainAreaPins(areaResponse?.result?.places ?? NO_AREA_PLACES, bounds, Boolean(previousResult))
      : places,
    [areaResponse, bounds, loading, places, previousResult],
  );
  const confirmedPlaces = confirmedSearchPlaces(search.state, confirmed);
  // 카드를 연 채 지도만 옮긴 경우 선택 핀을 유지한다. 종류를 바꾼 직후에는 이전 핀을 보여 주지 않는다.
  const areaPin = pinned && categories.includes(pinned.category) &&
    (!loading || areaResponse?.categories === categories) ? pinned : null;
  const clusterPlaces = useMemo(() => {
    const buffered = clusterMapEnabled ? coveredClusterArea?.result?.places : undefined;
    if (!buffered) return mapPlaces;
    // 넓은 범위의 중복 제거로 화면 안 장소가 빠질 수 있다.
    const bufferedIds = new Set(buffered.map(({ id }) => id));
    return mapPlaces.every(({ id }) => bufferedIds.has(id)) ? buffered : mapPlaces;
  }, [clusterMapEnabled, coveredClusterArea, mapPlaces]);
  const areaCanvasPlaces = useMemo(
    () => loadingRegionTransition
      ? NO_AREA_PLACES
      : withPinned(limitedWidePins ? NO_AREA_PLACES : clusterPlaces, areaPin),
    [loadingRegionTransition, limitedWidePins, clusterPlaces, areaPin],
  );
  const canvasPlaces = confirmed
    ? searchCanvasPlaces(true, confirmedPlaces, places, pinned, categories)
    : areaCanvasPlaces;
  const showAreaLoading = loading && !visibleRegions && areaCanvasPlaces.length === 0;
  const searchView = confirmed ? confirmedSearchSheet(search.state, confirmed) : null;
  useEffect(() => {
    if (!confirmed || !confirmedPlaces.length || framed.current === confirmed) return;
    const frame = requestAnimationFrame(() => {
      framed.current = confirmed;
      const { point, latitudeSpan, longitudeSpan } = clusterCenter(confirmedPlaces);
      setFocus({
      point,
      token: ++focusSequence.current,
      resultBounds: {
        minLatitude: point.latitude - Math.max(latitudeSpan / 2, 0.0005),
        maxLatitude: point.latitude + Math.max(latitudeSpan / 2, 0.0005),
        minLongitude: point.longitude - Math.max(longitudeSpan / 2, 0.0005),
        maxLongitude: point.longitude + Math.max(longitudeSpan / 2, 0.0005),
        },
      });
    });
    return () => cancelAnimationFrame(frame);
  }, [confirmed, confirmedPlaces]);
  const selected = canvasPlaces.find((place) => place.id === selectedId) ??
    (pinned?.id === selectedId ? pinned : null);
  const copy = copyResult?.id === selectedId ? copyResult.status : "idle";
  useEffect(() => {
    if (copyResult === null) return;
    const timer = setTimeout(() => setCopyResult(null), 1800);
    return () => clearTimeout(timer);
  }, [copyResult]);
  const copyAddress = async (id: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopyResult({ id, status: "done" });
    } catch {
      setCopyResult({ id, status: "failed" });
    }
  };
  // 가려진 주소는 카드를 열 때 좌표로 찾은 주소로 바꿔 보인다(#239). 못 찾으면 원래 주소 그대로다.
  const [, notifyAddress] = useState(0);
  // 찾은 주소(found)와 찾는 중(inFlight)을 들고 있는 상태 객체라서 한 번만 만든다. useMemo는 성능 최적화로만 보장되어
  // 다시 만들어질 수 있고, 그러면 이미 찾은 주소가 사라져 같은 카드에서 서버를 또 부른다(#239-S4).
  // dependencies는 앱을 시작할 때 한 번 만들어지는 값이라 처음 것을 쓴다. 바뀌어야 한다면 이 화면을 key로 새로 연다.
  const [addresses] = useState(
    () =>
      new PlaceAddressResolver(
        (placeId) => dependencies.places.resolveAddress(placeId),
        () => notifyAddress((count) => count + 1),
      ),
  );
  useEffect(() => {
    if (selected) addresses.request(selected);
  }, [selected, addresses]);
  const shownAddress = selected ? addresses.addressOf(selected) : null;
  const callHref = selected ? phoneHref(selected.phone) : null;
  const open24h = selected ? open24hLabel(selected) : null;
  const searchDistance = searchSelection && searchSelection === pinned && searchSelection.id === selected?.id
    ? searchSelection.distanceMeters
    : undefined;
  const selectedDistanceMeters = searchDistance !== undefined
    ? searchDistance
    : selected && reference?.kind === "me" ? Math.round(distanceBetween(reference.point, selected)) : null;
  const opening = selected ? openingLine(selected) : null;
  const sampleNote = "개발용 예시 장소예요. 실제 장소가 아니에요.";
  const mapNotice = result?.sample ? sampleNote : null;
  const sheetNote = mapNotice ?? dataAsOfLabel(result?.dataAsOf ?? null);
  const areaNote = previousResult?.sample ? sampleNote : sheetNote;
  const counts = countByCategory(places);
  const cardRef = useRef<HTMLElement>(null);
  // 키보드로 목록에서 카드를 열면 카드의 닫기 버튼으로, 카드를 닫으면 눌렀던 목록의 장소로 초점을 이어 준다(시트는 카드가 열리는 동안 사라진다)
  const listReturn = useRef<string | null>(null);
  const closeButton = useRef<HTMLButtonElement>(null);
  const hadCard = useRef(false);
  const selectedKey = selected?.id ?? null;
  useEffect(() => {
    if (selectedKey !== null) {
      hadCard.current = true;
      if (listReturn.current !== null || searchReturn.current !== null) closeButton.current?.focus();
      return;
    }
    if (!hadCard.current) return;
    hadCard.current = false;
    const returned = searchReturn.current;
    searchReturn.current = null;
    if (returned) {
      const field = returned.source === "pin" ? "data-place-pin" : "data-nearby-place";
      const from = document.querySelector<HTMLElement>("[" + field + '="' + CSS.escape(returned.id) + '"]');
      const handle = document.querySelector<HTMLElement>("[data-nearby-sheet] button[aria-expanded]");
      const target = searchFocusTarget(returned.source, Boolean(from?.getClientRects().length));
      (target === "handle" ? handle : from)?.focus();
      return;
    }
    const id = listReturn.current;
    listReturn.current = null;
    if (id === null) return;
    const row = document.querySelector<HTMLElement>(`[data-nearby-place="${CSS.escape(id)}"]`);
    const target = row?.getClientRects().length ? row : document.querySelector<HTMLElement>("[data-nearby-sheet] button[aria-expanded]");
    target?.focus();
  }, [selectedKey]);
  // 모든 화면 크기에서 모바일 카드가 지도 아래를 덮는다.
  // 브라우저 너비 대신 실제 카드 높이를 전달해 PC에서도 마커가 가려지지 않게 한다.
  // 아래에서 지도를 덮는 높이: 카드가 열려 있으면 카드, 아니면 시트(또는 숨은 시트를 여는 버튼)와 그 아래 여백. 선택한 마커와 내 위치 점을 보이는 영역 안에 두는 데 쓴다(#317-S4)
  const dock = useRef<HTMLDivElement>(null);
  const coveredBottom = useCallback(() => {
    const card = cardRef.current;
    if (card?.offsetParent instanceof HTMLElement) {
      return card.offsetParent.clientHeight - card.offsetTop;
    }
    const panel = dock.current;
    const surface = panel?.lastElementChild;
    if (!panel || !surface || !(panel.offsetParent instanceof HTMLElement)) return 0;
    return Math.max(0, panel.offsetParent.getBoundingClientRect().bottom - surface.getBoundingClientRect().top);
  }, []);
  // 시트가 커지면(크기를 바꾸거나 불러온 목록이 길어져서) 내 위치 점이 시트 뒤로 들어가지 않게 점을 보이는 영역의 가운데로 올린다(#317-S4, S5).
  // 점이 지도 영역 밖이면(사용자가 지도를 다른 동네로 옮겨 둠) 옮기지 않는다. 목록이 지도 영역을 따라 바뀌므로 보던 목록을 지키려는 것이다.
  // 작아질 때도 다시 맞추지 않는다
  const lastCovered = useRef(0);
  const referencePoint = reference?.point ?? null;
  const cardOpen = selected !== null;
  useEffect(() => {
    const surface = dock.current?.lastElementChild as HTMLElement | null;
    if (!surface) return;
    let recentered = false;
    const recenterIfGrown = () => {
      if (surface.hasAttribute("data-dragging")) return;
      const height = surface.offsetHeight;
      const grew = height - lastCovered.current > 8;
      lastCovered.current = height;
      if (!recentered && !cardOpen && !confirmed && !cluster && shouldRecenterOnGrow(grew, referencePoint, boundsRef.current) && referencePoint) {
        recentered = true;
        setFocus({ point: referencePoint, token: ++focusSequence.current, recenter: true });
      }
    };
    recenterIfGrown();
    if (typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(recenterIfGrown);
    observer.observe(surface);
    return () => observer.disconnect();
  }, [sheetSize, cardOpen, referencePoint, cluster, confirmed]);
  const clusterFocus = useRef<"open" | string[] | null>(null);
  useEffect(() => {
    const target = clusterFocus.current;
    if (!target) return;
    clusterFocus.current = null;
    const grip = document.querySelector<HTMLElement>("[data-nearby-sheet] button[aria-expanded]");
    if (target === "open") {
      document.querySelector<HTMLElement>('[data-nearby-sheet] button[aria-label="목록 숨기기"]')?.focus();
    }
    else {
      const marker = document.querySelector<HTMLElement>('[data-place-cluster="' + CSS.escape(clusterKey(target)) + '"]');
      (marker ?? grip ?? reopenButton.current)?.focus();
    }
  }, [cluster]);

  function openCluster(selection: PlaceClusterSelection) {
    selectOnMap(null);
    clusterFocus.current = "open";
    setClusterSize("half");
    setCluster(selection);
  }

  function closeCluster() {
    clusterFocus.current = cluster?.places.map((place) => place.id) ?? null;
    setCluster(null);
  }

  function selectRegion(region: PlaceRegion) {
    if (!level || visibleRegionLevel !== level) return;
    setCluster(null);
    setSelectedId(null);
    setPinned(null);
    setSelectedRegionCode(region.code);
    setFocus({ point: region, token: ++focusSequence.current, regionZoom: level === "PROVINCE" ? 12 : 13 });
  }

  const canvasProps = {
    center: PLACE_OVERVIEW_CENTER,
    places: canvasPlaces,
    regions: visibleRegions?.regions,
    provinceLabels: visibleRegionLevel === "PROVINCE",
    onRegionSelect: selectRegion,
    selectedRegionCode,
    areaNote,
    areaLoading: confirmed ? undefined : loading,
    selectedId: selected ? selectedId : null,
    onSelect: selectOnMap,
    onClusterOpen: confirmed ? () => document.querySelector<HTMLElement>("[data-nearby-sheet] button[aria-expanded]")?.focus() : openCluster,
    onBoundsChange,
    coveredBottom,
    placeSheetSize: sheetSize,
    focus,
    me: my.state.fix,
    searchArea: searchText === searchArea?.name ? searchArea : null,
  };
  // 시트에 보일 내용. 지도 영역의 조회 결과 하나이고, 거리의 기준이 있으면 거리를 붙여 가까운 순으로 보인다(#317-S4).
  // 지도 가운데에 따로 띄우던 안내(장소 없음, 종류를 모두 끔)는 시트 안으로 옮겼다
  const sheetResult = nearbySheetResult({ result, previous: areaResponse, categories, level, previousLevel, loading });
  const sheetView = areaSheetView({
    places: sheetResult?.places ?? places,
    loading,
    error,
    truncated: Boolean(sheetResult?.truncated),
    nothingChosen,
    reference: reference?.kind === "me" ? reference : null,
  });
  // 열린 목록은 누른 마커의 장소를 보존한다. 새 지도 영역 응답은 일반 목록만 갱신한다.
  const clusterView = cluster && {
    ...areaSheetView({
      places: cluster.places,
      loading: false,
      error: "",
      truncated: false,
      nothingChosen,
      reference,
    }),
    title: "묶인 장소",
  };
  // 같은 영역을 재시도하는 동안에는 안내를 유지해 다시 불러오기 버튼의 초점을 지킨다.
  const clusterAreaError = areaResponse?.bounds === bounds && areaResponse?.categories === categories
    ? areaResponse.error
    : "";

  // 숨은 영역 목록을 다시 여는 버튼을 보일 때. 내 위치 버튼과 같은 줄에 놓는다
  const reopenShown = !searchView && !(cluster && clusterView) && !visibleRegions && !waitingForRegions && sheetSize === "hidden";
  return (
    <div className={styles.page}>
      {/* 화면 제목은 눈에는 보이지 않게 두고 스크린리더에는 읽힌다. 지도가 화면을 채운다(#317-S1) */}
      <div className="visually-hidden">
        <PageHeading
          eyebrow="PLACES"
          title="지도"
          body="내 주변의 동물병원·동물미용·동물보호센터를 지도에서 찾아보세요."
        />
      </div>
      <div
        className={mapStyles.stage}
        data-places-stage=""
        data-mode={mode}
        aria-busy={loading}
      >
        {clientId && !naverFailed ? (
          <NaverPlaceCanvas
            key={sessionGeneration}
            sessionGeneration={sessionGeneration}
            {...canvasProps}
            clientId={clientId}
            onUnavailable={() => setNaverFailed(true)}
          />
        ) : (
          <StaticPlaceCanvas {...canvasProps} center={DEFAULT_MAP_CENTER} />
        )}

        {searchOpen ? (
          <PlaceSearchPanel
            center={searchCenter}
            initialText={searchText}
            search={search}
            onConfirm={confirmSearch}
            onAreaSelect={selectSearchArea}
            onNearby={startNearby}
            onClose={closeSearch}
          />
        ) : <div className={styles.searchBar}>
          <button
            ref={searchBar}
            type="button"
            className={styles.searchOpen}
            aria-haspopup="dialog"
            onClick={openSearch}
          >
            <Icon name="search" size={18} />
            <span className={searchText ? styles.searchValue : undefined}>
              {searchText || "지역·역·장소 이름이나 주소 검색"}
            </span>
          </button>
          {searchText && (
            <button
              type="button"
              className={styles.searchClear}
              aria-label="검색 지우기"
              onClick={clearSearch}
            >
              <Icon name="close" size={16} />
            </button>
          )}
        </div>}

        {!confirmed && <div className={styles.filters} role="group" aria-label="장소 종류">
          {PLACE_CATEGORIES.map((category) => {
            const on = categories.includes(category);
            return (
              <button
                key={category}
                type="button"
                className={styles.filter}
                aria-pressed={on}
                style={
                  { "--dot": PLACE_STYLE[category].color } as React.CSSProperties
                }
                onClick={() => {
                  setCluster(null);
                  setCategories((current) => toggleCategory(current, category));
                }}
              >
                <span className={styles.dot} aria-hidden="true" />
                {PLACE_STYLE[category].label}
                {on && result && !error && <b>{counts[category]}</b>}
              </button>
            );
          })}
        </div>}

        {/* 지도 아래쪽 묶음: 위쪽에 "내 위치" 버튼, 아래에 가까운 순 목록 시트. 카드가 열려 있으면 카드가 지도 아래를 덮으므로 함께 숨긴다 */}
        {!selected && (
          <div ref={dock} className={searchView || clusterView || sheetSize !== "hidden" ? styles.dock + " " + styles.dockAttached : styles.dock}>
            {/* 가운데 목록 버튼과 겹치지 않게 예시 장소 안내는 버튼 줄 위에 따로 둔다 */}
            {reopenShown && mapNotice && !cluster && !searchOpen && (
              <p className={styles.dataPill + " " + styles.dockNotice}>{mapNotice}</p>
            )}
            {!searchView && (loadingRegionTransition || (cluster ? clusterSize : sheetSize) !== "full") && (
            <div className={styles.dockRow}>
              {!cluster && !searchOpen && !reopenShown && (sheetSize === "hidden" || loadingRegionTransition) &&
                (showAreaLoading || mapNotice) && (
                  <p className={styles.dataPill} role={showAreaLoading ? "status" : undefined}>
                    {showAreaLoading ? "이 지역 장소를 불러오는 중…" : mapNotice}
                  </p>
              )}
              {/* 숨은 시트를 여는 버튼은 내 위치 버튼과 한 줄의 가운데에 둔다. 불러오는 중이라는 안내도 이 버튼이 대신 보인다(고침 #1007) */}
              {reopenShown && (
                <button
                  ref={reopenButton}
                  type="button"
                  className={styles.reopen}
                  aria-disabled={loadingRegionTransition}
                  aria-busy={showAreaLoading}
                  onClick={() => {
                    if (!loadingRegionTransition) changeSheetSize("half");
                  }}
                >
                  <Icon name="menu" size={18} />
                  <span role="status">
                    {showAreaLoading
                      ? "이 지역 장소 불러오는 중…"
                      : reopenButtonLabel(opened, reference !== null, sheetCount(sheetView), sheetView.countMore === true)}
                  </span>
                </button>
              )}
              {regionCandidates && (
                <a className={styles.boundarySource} href="https://www.data.go.kr/data/15123903/openapi.do"
                  target="_blank" rel="noreferrer">경계 · 국토교통부 브이월드</a>
              )}
              <MyLocationButton
                reading={my.state.status === "reading"}
                located={my.state.fix !== null}
                supported={my.supported}
                onPress={() => void my.press()}
              />
            </div>
            )}
            {searchView && confirmed ? (
              <NearbySheet
                view={searchView}
                searchQuery={confirmed}
                searchAreas={confirmedSearchAreas(search.state, confirmed)}
                onSearchAreaPick={selectSearchArea}
                size={searchSize}
                note={search.state.result?.sample ? "개발용 예시 장소예요. 실제 장소가 아니에요." : null}
                onToggle={() => setSearchSize(searchSize === "small" ? "half" : searchSize === "half" ? "full" : "small")}
                onResize={(next) => next === "hidden" ? clearSearch() : setSearchSize(next)}
                onClose={clearSearch}
                onPick={(place) => {
                  const hit = confirmedPlaces.find((result) => result.id === place.id);
                  if (hit) chooseResult(hit, confirmed, "row");
                }}
                onRetry={search.retry}
              />
            ) : cluster && clusterView ? (
              <NearbySheet
                view={clusterView}
                size={clusterSize}
                note={cluster.note}
                areaFailure={clusterAreaError ? { message: clusterAreaError, retrying: loading } : undefined}
                onToggle={() => setClusterSize(clusterSize === "small" ? "half" : clusterSize === "half" ? "full" : "small")}
                onResize={(next) => next === "hidden" ? closeCluster() : setClusterSize(next)}
                onClose={closeCluster}
                onPick={chooseNearby}
                onRetry={() => setAttempt((count) => count + 1)}
              />
            ) : visibleRegions || waitingForRegions || sheetSize === "hidden" ? null : (
              <NearbySheet
                view={sheetView}
                filters={{
                  categories,
                  onPick: pickSheetCategory,
                  nearby: reference?.kind === "me",
                }}
                size={sheetSize}
                note={sheetNote}
                onToggle={() => changeSheetSize(toggledSheetSize(sheetSize))}
                onResize={changeSheetSize}
                onClose={() => changeSheetSize("hidden")}
                onPick={chooseNearby}
                onRetry={() => setAttempt((count) => count + 1)}
              />
            )}
          </div>
        )}
        <LocationNotice
          status={my.state.status}
          onContinue={() => void my.continueIntro()}
          onDismiss={my.dismiss}
          onRetry={() => void my.press()}
        />

        {/* 지도 영역 조회 오류(#172-S18). 시트가 열려 있으면 시트 안에 보이고, 카드가 열려 있으면 가운데 안내로 보인다.
            시트가 숨어 있으면(처음 상태 등) 오류를 시트로 알릴 수 없으므로 위쪽에 같은 알림을 보인다(#317-S8) */}
        {error && !confirmed && !selected && !cluster && sheetSize === "hidden" && (
          <div className={styles.areaError} role="alert">
            <span>지도의 장소를 불러오지 못했어요</span>
            <button type="button" onClick={() => setAttempt((count) => count + 1)}>
              다시 불러오기
            </button>
          </div>
        )}
        {error && !confirmed && selected && (
          <div className={mapStyles.message} role="alert">
            <strong>장소를 불러오지 못했어요</strong>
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

        {selected && (
          <aside
            ref={cardRef}
            className={`${mapStyles.sheet} ${styles.card}`}
            aria-label="선택한 장소"
          >
            <div className={mapStyles.grab} aria-hidden="true" />
            <button
              ref={closeButton}
              type="button"
              className={styles.close}
              aria-label="장소 카드 닫기"
              onClick={() => selectOnMap(null)}
            >
              <Icon name="close" size={18} />
            </button>
            <div className={styles.tags}>
              <p
                className={styles.kind}
                style={
                  { "--kind": PLACE_STYLE[selected.category].color } as React.CSSProperties
                }
              >
                <span
                  aria-hidden="true"
                  dangerouslySetInnerHTML={{
                    __html: placeMarkup(selected.category, false, 20),
                  }}
                />
                {PLACE_STYLE[selected.category].label}
              </p>
            </div>
            <div>
              <div className={styles.cardTitleRow}>
                <h2>{selected.name}</h2>
                {open24h && <span className={styles.badge24}>{open24h}</span>}
              </div>
              {selectedDistanceMeters !== null && (
                <p className={styles.cardDistance}>
                  {searchDistance === undefined ? "내 위치에서" : "검색 전 지도 중심에서"}{" "}
                  <strong>{distanceLabel(selectedDistanceMeters)}</strong>
                </p>
              )}
            </div>
            <div className={styles.addressRow}>
              <p className={styles.address}>
                <Icon name="pin" size={16} />
                <span>{shownAddress ?? "주소 정보 없음"}</span>
              </p>
              {shownAddress && (
                <button
                  type="button"
                  className={styles.copy}
                  onClick={() => void copyAddress(selected.id, shownAddress)}
                >
                  <Icon name={copy === "done" ? "check" : "copy"} size={16} />
                  {copy === "done" ? "복사 완료" : copy === "failed" ? "복사 실패" : "주소 복사"}
                </button>
              )}
            </div>
            {callHref && (
              <a className={styles.call} href={callHref}>
                <Icon name="phone" size={18} />
                전화 걸기
              </a>
            )}
            {(opening || callHref) && (
              <ul className={styles.facts}>
                {opening && (
                  <li>
                    <Icon name="clock" size={19} />
                    {opening}
                  </li>
                )}
                {callHref && (
                  <li>
                    <Icon name="phone" size={18} />
                    <span className={styles.number}>{selected.phone}</span>
                  </li>
                )}
              </ul>
            )}
            <p className={styles.source}>
              {sourceLine(selected.category, result?.dataAsOf ?? null)}
            </p>
            <span className="visually-hidden" role="status">
              {copy === "done" ? "주소를 복사했어요" : copy === "failed" ? "주소를 복사하지 못했어요" : ""}
            </span>
          </aside>
        )}
      </div>
    </div>
  );
}
