"use client";
import { useCallback, useRef, type PointerEvent } from "react";
import { SHEET_DRAG_THRESHOLD, sheetDragHeights, snapSheetSize } from "../utils/sheetDrag";
import type { SheetSize } from "../utils/sheetState";
import { Icon } from "@/components/Icon";
import { PLACE_CATEGORIES, type Place, type PlaceCategory, type SearchArea } from "../types/Place";
import type { SheetView } from "../utils/nearbyView";
import { displayAddress } from "../utils/placeAddress";
import { highlightParts } from "../utils/placeSearchView";
import { open24hLabel } from "../utils/placeCard";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import styles from "./NearbySheet.module.css";
import searchStyles from "./PlaceSearchPanel.module.css";

// 지도 아래쪽의 "이 지역 장소" 시트(#317-S3~S6). 작게·절반·전체를 오가고 ✕로 숨긴다.
// 장소를 누르면 지도가 그 장소로 옮겨 가고 카드가 열린다. 숨은 상태의 버튼은 PlacesScreen이 그린다.
// 거리의 기준(내 위치 등)을 알면 줄마다 거리가 붙는다.
export function NearbySheet({
  view,
  size,
  note,
  onToggle,
  onResize,
  onClose,
  onPick,
  onRetry,
  areaFailure,
  searchQuery,
  searchAreas,
  onSearchAreaPick,
  filters,
}: {
  view: SheetView;
  size: "small" | "half" | "full";
  // 목록 아래에 붙는 한 줄(데이터 기준일, 예시 장소 안내)
  note: string | null;
  // 손잡이를 눌러 작게 → 절반 → 전체로 순환
  onToggle: () => void;
  onResize: (next: SheetSize) => void;
  // ✕: 시트를 숨긴다
  onClose: () => void;
  onPick: (place: Place) => void;
  onRetry: () => void;
  areaFailure?: { message: string; retrying: boolean };
  searchQuery?: string;
  searchAreas?: SearchArea[];
  onSearchAreaPick?: (area: SearchArea) => void;
  filters?: {
    categories: readonly PlaceCategory[];
    onPick: (category: PlaceCategory | "all") => void;
    nearby: boolean;
  };
}) {
  const panel = useRef<HTMLElement>(null);
  const handle = useRef<HTMLButtonElement>(null);
  // 안내가 사라질 때 재시도 버튼에 남은 초점을 같은 시트 안으로 이어 준다.
  const areaRetryRef = useCallback((button: HTMLButtonElement | null) => {
    if (!button) return;
    return () => {
      if (button.ownerDocument.activeElement === button) {
        handle.current?.focus({ preventScroll: true });
      }
    };
  }, []);
  const suppressClick = useRef(false);
  const settle = useRef<Animation | null>(null);
  const drag = useRef<{
    pointer: number;
    startY: number;
    startHeight: number;
    lastY: number;
    lastTime: number;
    velocity: number;
    moved: boolean;
    heights: ReturnType<typeof sheetDragHeights>;
  } | null>(null);

  function startDrag(event: PointerEvent<HTMLDivElement>) {
    const sheet = panel.current;
    const dock = sheet?.parentElement;
    if (!event.isPrimary || event.button !== 0 || !sheet || !dock) return;
    const dockHeight = dock.clientHeight;
    const startHeight = sheet.getBoundingClientRect().height;
    settle.current?.cancel();
    // 한 행과 안내가 실제로 차지하는 높이를 재서 작은 크기의 기준으로 쓴다.
    sheet.dataset.size = "small";
    const smallHeight = sheet.getBoundingClientRect().height;
    sheet.dataset.size = size;
    suppressClick.current = false;
    drag.current = {
      pointer: event.pointerId,
      startY: event.clientY,
      startHeight,
      lastY: event.clientY,
      lastTime: event.timeStamp,
      velocity: 0,
      moved: false,
      heights: sheetDragHeights(dockHeight, smallHeight),
    };
  }

  function moveDrag(event: PointerEvent<HTMLDivElement>) {
    const current = drag.current;
    if (!current || event.pointerId !== current.pointer || !panel.current) return;
    const distance = current.startY - event.clientY;
    if (!current.moved && Math.abs(distance) < SHEET_DRAG_THRESHOLD) return;
    if (!current.moved) {
      current.moved = true;
      event.currentTarget.setPointerCapture(event.pointerId);
    }
    const elapsed = event.timeStamp - current.lastTime;
    if (elapsed > 0) current.velocity = (current.lastY - event.clientY) / elapsed;
    current.lastY = event.clientY;
    current.lastTime = event.timeStamp;
    panel.current.dataset.dragging = "";
    panel.current.style.height = Math.max(0, Math.min(current.heights.full, current.startHeight + distance)) + "px";
  }

  function endDrag(event: PointerEvent<HTMLDivElement>, commit: boolean) {
    const current = drag.current;
    const sheet = panel.current;
    if (!current || event.pointerId !== current.pointer || !sheet) return;
    drag.current = null;
    suppressClick.current = current.moved;
    if (!current.moved) return;
    const releasedHeight = sheet.getBoundingClientRect().height;
    delete sheet.dataset.dragging;
    sheet.style.removeProperty("height");
    const distance = current.startY - event.clientY;
    const velocity = event.timeStamp - current.lastTime < 100 ? current.velocity : 0;
    const next = commit
      ? snapSheetSize(current.heights, current.startHeight + distance, velocity, size, distance)
      : size;
    if (next !== "hidden" && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      settle.current = sheet.animate(
        [{ height: releasedHeight + "px", maxHeight: "none" }, { height: current.heights[next] + "px", maxHeight: "none" }],
        { duration: 185, easing: "cubic-bezier(0.2, 0.75, 0.25, 1)" },
      );
    }
    if (next !== size) onResize(next);
  }

  const body = view.body;
  // 목록·없음 어느 쪽이든 서버의 잘림 안내를 잃지 않는다
  const bodyNote = "note" in body ? body.note : null;
  return (
    <section
      ref={panel}
      className={styles.sheet + " " + styles.attached}
      aria-label={view.title + " 목록"}
      tabIndex={searchQuery ? -1 : undefined}
      data-size={size}
      data-nearby-sheet=""
      data-area-list={filters ? "" : undefined}
    >
      <div
        className={styles.dragSurface}
        onPointerDown={startDrag}
        onPointerMove={moveDrag}
        onPointerUp={(event) => endDrag(event, true)}
        onPointerCancel={(event) => endDrag(event, false)}
        onLostPointerCapture={(event) => {
          if (event.target === event.currentTarget) endDrag(event, false);
        }}
        onPointerLeave={(event) => {
          if (!drag.current?.moved) endDrag(event, false);
        }}
      >
        <button
          type="button"
          ref={handle}
          className={styles.head}
          aria-expanded={size !== "small"}
          aria-label={view.title + " 목록 크기 바꾸기"}
          onClick={(event) => {
            if (event.detail === 0 || !suppressClick.current) onToggle();
            suppressClick.current = false;
          }}
        >
          <span className={styles.grab} aria-hidden="true" />
        </button>
        <div className={styles.heading}>
          <span className={styles.title}>{view.title}</span>
          <span className={styles.summary} role="status">{view.summary}</span>
        </div>
      </div>

      <button
        type="button"
        className={styles.close}
        aria-label="목록 숨기기"
        onClick={onClose}
      >
        <Icon name="close" size={16} />
      </button>

      {filters && (
        <div className={styles.filters} role="group" aria-label="목록의 장소 종류">
          {(["all", ...PLACE_CATEGORIES] as const).map((category) => (
            <button
              key={category}
              type="button"
              aria-pressed={category === "all"
                ? filters.categories.length === PLACE_CATEGORIES.length
                : filters.categories.length < PLACE_CATEGORIES.length && filters.categories.includes(category)}
              onClick={() => filters.onPick(category)}
            >
              {category === "all" ? "전체" : PLACE_STYLE[category].label}
            </button>
          ))}
        </div>
      )}
      {filters?.nearby && body.kind === "rows" && (
        <p className={styles.sort}>내 위치 기준 · 가까운 순</p>
      )}
      <div className={styles.body} aria-busy={body.kind === "loading"}>
        {areaFailure && (
          <div className={styles.areaFailure}>
            <div role="status">
              <strong>지도 영역의 장소를 불러오지 못했어요</strong>
              <p>{areaFailure.message}</p>
            </div>
            <button
              type="button"
              className={styles.action}
              ref={areaRetryRef}
              aria-disabled={areaFailure.retrying}
              onClick={() => { if (!areaFailure.retrying) onRetry(); }}
            >
              {areaFailure.retrying ? "불러오는 중…" : "다시 불러오기"}
            </button>
          </div>
        )}
        {body.kind === "loading" && (
          <ul className={styles.skeleton} aria-hidden="true">
            {[0, 1, 2].map((item) => (
              <li key={item}>
                <span />
                <span />
              </li>
            ))}
          </ul>
        )}

        {body.kind === "error" && (
          <div className={styles.message} role="alert">
            <strong>장소를 불러오지 못했어요</strong>
            <p>{body.message}</p>
            <button type="button" className={styles.action} onClick={onRetry}>
              다시 불러오기
            </button>
          </div>
        )}

        {body.kind === "nothingChosen" && (
          <div className={styles.message}>
            <strong>{body.text}</strong>
            <p>{filters ? "전체를 누르면 모든 종류를 볼 수 있어요." : "위쪽 칩을 눌러 병원·미용·보호센터를 켤 수 있어요."}</p>
          </div>
        )}

        {Boolean(searchAreas?.length) && onSearchAreaPick && (
          <section className={searchStyles.recent} aria-label="지역·지하철역">
            <h3>지역·지하철역</h3>
            <ul className={searchStyles.results}>
              {searchAreas?.map((area) => (
                <li key={JSON.stringify([area.type, area.name, area.latitude, area.longitude])}>
                  <button type="button" className={searchStyles.result} onClick={() => onSearchAreaPick(area)}>
                    <span className={searchStyles.text}>
                      <span className={searchStyles.name}>{area.name}</span>
                      <span className={searchStyles.meta}>{area.description}</span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        )}

        {body.kind === "none" && !searchAreas?.length && (
          <div className={styles.message}>
            <strong>{body.text}</strong>
            {filters && filters.categories.length < PLACE_CATEGORIES.length && (
              <button type="button" className={styles.action} onClick={() => filters.onPick("all")}>
                전체 장소 보기
              </button>
            )}
          </div>
        )}

        {body.kind === "rows" && (
          <ul className={styles.rows} aria-label={view.title}>
            {body.rows.map(
              ({ place, distance }) => {
                const open24h = open24hLabel(place);
                return (
                  <li key={place.id}>
                    <button
                      type="button"
                      className={styles.row}
                      data-nearby-place={place.id}
                      onClick={() => onPick(place)}
                    >
                      <span
                        className={styles.kind}
                        aria-hidden="true"
                        dangerouslySetInnerHTML={{
                          __html: placeMarkup(place.category, false, 30),
                        }}
                      />
                      <span className={styles.text}>
                        <span className={styles.name}>
                          <span>{renderSearchText(place.name, searchQuery)}</span>
                        </span>
                        <span className={styles.meta}>
                          {searchQuery || filters ? (
                            <>
                              {distance && <>{distance} · </>}
                              <span className="visually-hidden">{PLACE_STYLE[place.category].label} · </span>
                            </>
                          ) : <>{PLACE_STYLE[place.category].label} · </>}
                          {renderSearchText(displayAddress(place.address) ?? "주소 정보 없음", searchQuery)}
                        </span>
                        {/* 배지는 이름 아래 줄에 둔다. 이름 옆에 두면 이름이 잘린다 */}
                        {open24h && (
                          <span className={styles.badge24}>{open24h}</span>
                        )}
                      </span>
                      {distance && !searchQuery && !filters && (
                        <span className={styles.distance}>{distance}</span>
                      )}
                    </button>
                  </li>
                );
              },
            )}
          </ul>
        )}

        {(note || bodyNote) && (
          <p className={styles.note}>
            {bodyNote}
            {bodyNote && note && <br />}
            {note}
          </p>
        )}
      </div>
    </section>
  );
}

function renderSearchText(text: string, query?: string) {
  if (!query) return text;
  return highlightParts(text, query).map((part, index) =>
    part.match ? <mark key={index}>{part.text}</mark> : <span key={index}>{part.text}</span>,
  );
}
