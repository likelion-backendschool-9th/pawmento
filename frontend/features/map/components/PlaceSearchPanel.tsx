"use client";
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import type { MapPoint } from "@/features/map/types/MapBounds";
import type { PlaceHit, SearchArea } from "@/features/map/types/Place";
import type { usePlaceSearch } from "../hooks/usePlaceSearch";
import { LocateGlyph } from "./MyLocationArt";
import { useRecentSearches } from "../hooks/useRecentSearches";
import { distanceLabel } from "../utils/placeDistance";
import { displayAddress } from "../utils/placeAddress";
import { open24hLabel } from "../utils/placeCard";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import { highlightParts, SEARCH_SUGGESTIONS, searchView } from "../utils/placeSearchView";
import { SEARCH_TEXT_MESSAGES, checkSearchText } from "../utils/placeSearchText";
import styles from "./PlaceSearchPanel.module.css";

function Highlight({ text, query }: { text: string; query: string }) {
  return (
    <>
      {highlightParts(text, query).map((part, index) =>
        part.match ? <mark key={index}>{part.text}</mark> : <span key={index}>{part.text}</span>,
      )}
    </>
  );
}

// 정보 지도의 장소 검색 화면(#195-S9, S10, S11, S12, S13, S14). 이름이나 주소를 입력하면 멈춘 뒤 검색하고, 입력이 없으면 최근 검색어를 보인다.
// 확정한 검색어를 최근 검색어에 남긴다. 확정된 지도와 목록은 부모가 그린다.
// initialText가 있으면 그 검색어로 바로 검색해 열린다(고른 장소의 검색창을 다시 눌렀을 때).
export function PlaceSearchPanel({
  center,
  initialText = "",
  search,
  onConfirm,
  onAreaSelect,
  onNearby,
  onClose,
}: {
  center: MapPoint | null;
  initialText?: string;
  search: ReturnType<typeof usePlaceSearch>;
  onAreaSelect: (area: SearchArea) => void;
  onConfirm: (text: string, place?: PlaceHit) => void;
  // 검색어 없이 "내 위치 주변 보기"를 고른다(#226-S9). 검색 화면을 닫고 내 위치 동작을 시작하는 일은 부모가 한다
  onNearby: () => void;
  onClose: () => void;
}) {
  const { state, setInput, beginComposition, endComposition, confirm, retry } = search;
  const recent = useRecentSearches();
  const [text, setText] = useState(initialText);
  const panel = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);
  // 한글 같은 조합 입력 중인지. 조합 중의 글자(강나)로는 검색하지 않고, 조합이 끝난 글자(강남)로 검색한다
  const composing = useRef(false);
  const [isComposing, setIsComposing] = useState(false);
  // 검색은 종류 칩과 상관없이 세 종류 모두에서 찾는다(칩을 모두 꺼도 검색은 되어야 한다)
  const context = useMemo(
    () => (center ? { center: { latitude: center.latitude, longitude: center.longitude } } : {}),
    [center],
  );

  // 다시 열린 검색창은 지난 검색어로 바로 검색한다
  useEffect(() => {
    if (initialText.trim() !== "") setInput(initialText, context);
    // 열릴 때 한 번만 한다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useLayoutEffect(() => {
    const dialog = panel.current;
    if (!dialog) return;
    const viewport = window.visualViewport;
    function fitViewport() {
      if (!dialog || !viewport) return;
      dialog.style.setProperty("--search-height", viewport.height + "px");
      dialog.style.setProperty("--search-top", viewport.offsetTop + "px");
    }

    fitViewport();
    dialog.showModal();
    input.current?.focus({ preventScroll: true });
    viewport?.addEventListener("resize", fitViewport);
    viewport?.addEventListener("scroll", fitViewport);
    return () => {
      viewport?.removeEventListener("resize", fitViewport);
      viewport?.removeEventListener("scroll", fitViewport);
      dialog.close();
    };
  }, []);

  function change(next: string) {
    setText(next);
    setInput(next, context);
  }

  // 입력 칸의 글자는 바로 바꾸되, 조합 중에는 검색 타이머를 시작하지 않는다
  function type(next: string) {
    setText(next);
    if (!composing.current) setInput(next, context);
  }

  // 최근 검색어나 제안을 눌러 그 검색어로 바로 검색한다(#195-S14)
  function submit(next: string, place?: PlaceHit) {
    if (composing.current || !confirm(next, context)) return;
    recent.add(next);
    input.current?.blur();
    onConfirm(next.trim(), place);
  }

  const view = searchView(state, recent.items.length > 0);
  const places = state.result?.places ?? [];
  const areas = state.result?.areas ?? [];
  const canSubmit = checkSearchText(text).ok;
  const candidatesDisabled = isComposing || state.status === "loading";
  // 새 결과가 도착하거나 보이는 내용이 바뀌면 목록을 맨 위부터 보인다(이전 스크롤 위치가 남아 첫 결과가 가려지지 않게)
  useEffect(() => {
    body.current?.scrollTo({ top: 0 });
  }, [state.result, view]);
  const shown = state.text.trim();
  const problem = checkSearchText(state.text);
  const announcement =
    view === "results"
      ? `검색 결과 ${places.length}곳${state.result?.truncated ? " 이상" : ""}`
      : view === "empty"
        ? "맞는 장소가 없어요"
        : view === "error"
          ? "검색하지 못했어요"
          : view === "searching"
            ? "찾는 중이에요"
            : "";

  return (
    <dialog
      ref={panel}
      className={styles.panel}
      aria-label="장소 검색"
      onCancel={(event) => {
        event.preventDefault();
        if (!composing.current) onClose();
      }}
    >
      <form
        className={styles.bar}
        role="search"
        id="map-place-search-form"
        onSubmit={(event) => {
          // 키보드의 검색을 누르면 최근 검색어에 남기고 키보드를 내려 결과가 보이게 한다(#195-S14)
          event.preventDefault();
          event.stopPropagation();
          if (!composing.current) submit(text);
        }}
      >
        <button type="button" className={styles.back} onClick={onClose} aria-label="검색 닫기">
          <Icon name="chevron" size={20} />
        </button>
        <div className={styles.field}>
          <label htmlFor="map-place-search-input" className="visually-hidden">병원·미용·보호센터 이름이나 주소</label>
          <Icon name="search" size={18} />
          <input
            ref={input}
            id="map-place-search-input"
            type="search"
            enterKeyHint="search"
            autoComplete="off"
            autoCapitalize="off"
            spellCheck={false}
            value={text}
            placeholder="지역·역·장소 이름이나 주소"
            onChange={(event) => type(event.target.value)}
            onCompositionStart={() => {
              composing.current = true;
              setIsComposing(true);
              beginComposition();
            }}
            onCompositionEnd={(event) => {
              // 조합이 끝난 글자로 검색한다. 브라우저에 따라 마지막 input 이벤트가 조합 끝보다 먼저일 수 있어 여기서 한 번 더 읽는다
              composing.current = false;
              setIsComposing(false);
              setText(event.currentTarget.value);
              endComposition(event.currentTarget.value, context);
            }}
          />
          {text !== "" && (
            <button
              type="button"
              className={styles.clear}
              aria-label="입력 지우기"
              onClick={() => {
                change("");
                input.current?.focus();
              }}
            >
              <Icon name="close" size={16} />
            </button>
          )}
        </div>
      </form>

      {canSubmit && (
        <button type="submit" form="map-place-search-form" className={styles.submit} disabled={isComposing}>
          <Icon name="search" size={20} />
          <span><strong>{text.trim()}</strong> 검색</span>
        </button>
      )}

      <div ref={body} className={styles.body} aria-busy={state.status === "loading"}>
        <p className="visually-hidden" role="status">
          {announcement}
        </p>

        {(view === "recent" || view === "guide") && (
          <button type="button" className={styles.nearby} onClick={onNearby}>
            <span className={styles.nearbyIcon} aria-hidden="true">
              <LocateGlyph located={false} />
            </span>
            <span>내 위치 주변 보기</span>
          </button>
        )}

        {view === "recent" && (
          <section className={styles.recent} aria-label="최근 검색어">
            <header>
              <h2>최근 검색어</h2>
              <button type="button" className={styles.link} onClick={recent.clear}>
                전체 삭제
              </button>
            </header>
            <ul>
              {recent.items.map((item) => (
                <li key={item}>
                  <button type="button" className={styles.recentItem} onClick={() => submit(item)}>
                    <Icon name="clock" size={17} />
                    <span>{item}</span>
                  </button>
                  <button
                    type="button"
                    className={styles.remove}
                    aria-label={`최근 검색어 ${item} 지우기`}
                    onClick={() => recent.remove(item)}
                  >
                    <Icon name="close" size={16} />
                  </button>
                </li>
              ))}
            </ul>
          </section>
        )}

        {view === "guide" && (
          <p className={styles.guide}>
            지역, 지하철역, 장소 이름이나 주소를 두 글자 이상 입력해 보세요.
            <br />
            예: 서울숲, 강남
          </p>
        )}

        {view === "invalid" && !problem.ok && (
          <p className={styles.guide} role="alert">
            {SEARCH_TEXT_MESSAGES[problem.problem]}
          </p>
        )}

        {view === "searching" && <p className={styles.guide}>찾는 중이에요…</p>}

        {(view === "results" || view === "empty") && state.status === "done" && state.result?.areas === null && (
          <p className={styles.guide}>지역·지하철역을 불러오지 못했어요. 장소는 계속 검색할 수 있어요.</p>
        )}

        {view === "results" && areas.length > 0 && (
          <section className={styles.recent} aria-label="지역·지하철역">
            <h2>지역·지하철역</h2>
            <ul className={styles.results}>
              {areas.map((area) => (
                <li key={JSON.stringify([area.type, area.name, area.latitude, area.longitude])}>
                  <button
                    type="button"
                    className={styles.result}
                    disabled={candidatesDisabled}
                    onClick={() => {
                      if (composing.current) return;
                      recent.add(area.name);
                      onAreaSelect(area);
                    }}
                  >
                    <span className={styles.text}>
                      <span className={styles.name}>{area.name}</span>
                      <span className={styles.meta}>{area.description}</span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        )}

        {view === "results" && places.length > 0 && (
          <>
            <ul
              className={`${styles.results} ${candidatesDisabled ? styles.stale : ""}`}
              aria-label="장소 이름"
            >
              {places.map((place) => {
                const open24h = open24hLabel(place);
                return (
                  <li key={place.id}>
                    <button
                      type="button"
                      className={styles.result}
                      // 새 결과가 오기 전의 이전 결과는 누를 수 없다(#195-S11)
                      disabled={candidatesDisabled}
                      onClick={() => {
                        if (candidatesDisabled) return;
                        // 결과를 누른 검색어를 최근 검색어에 남기고 고른 장소를 알린다(#195-S11, S14)
                        submit(state.text, place);
                      }}
                    >
                      <span
                        className={styles.kindIcon}
                        aria-hidden="true"
                        dangerouslySetInnerHTML={{ __html: placeMarkup(place.category, false, 28) }}
                      />
                      <span className={styles.text}>
                        <span className={styles.name}>
                          {/* 장소 이름은 한 덩어리로 묶는다. 묶지 않으면 강조 조각 사이에도 간격이 생겨 "서울동물병원"이 "서울 동물 병원"처럼 보인다 */}
                          <span>
                            <Highlight text={place.name} query={state.text} />
                          </span>
                        </span>
                        <span className={styles.meta}>
                          {place.distanceMeters !== null && <>{distanceLabel(place.distanceMeters)} · </>}
                          <span className="visually-hidden">{PLACE_STYLE[place.category].label} · </span>
                          <Highlight text={displayAddress(place.address) ?? "주소 정보 없음"} query={state.text} />
                        </span>
                        {/* 배지는 이름 아래 줄에 둔다(목록 시트와 같다) */}
                        {open24h && <span className={styles.badge24}>{open24h}</span>}
                      </span>
                    </button>
                  </li>
                );
              })}
            </ul>
            {state.result?.truncated && state.status !== "loading" && (
              <p className={styles.more}>더 있어요. 더 자세히 입력해 보세요</p>
            )}
          </>
        )}

        {view === "empty" && (
          <div className={styles.message}>
            <strong>‘{shown}’에 맞는 장소가 없어요</strong>
            <p>이름이나 주소 일부로 다시 검색해 보세요.</p>
            <div className={styles.suggest}>
              {SEARCH_SUGGESTIONS.map((suggestion) => (
                <button key={suggestion} type="button" onClick={() => submit(suggestion)}>
                  {suggestion}
                </button>
              ))}
            </div>
          </div>
        )}

        {view === "error" && (
          <div className={styles.message} role="alert">
            <strong>검색하지 못했어요</strong>
            <p>{state.message}</p>
            <button type="button" className="button primary" onClick={retry}>
              다시 시도
            </button>
          </div>
        )}
      </div>
    </dialog>
  );
}
