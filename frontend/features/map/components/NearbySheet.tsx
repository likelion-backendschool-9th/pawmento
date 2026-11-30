"use client";
import { Icon } from "@/components/Icon";
import type { Place } from "../types/Place";
import type { SheetView } from "../utils/nearbyView";
import { displayAddress } from "../utils/placeAddress";
import { open24hLabel } from "../utils/placeCard";
import { PLACE_STYLE, placeMarkup } from "../utils/placeMarkup";
import styles from "./NearbySheet.module.css";

// 지도 아래쪽의 "이 지역 장소" 시트(#317-S3~S6). 작게(첫 한 곳)와 절반·전체(여러 곳)를 오가고 ✕로 숨긴다.
// 장소를 누르면 지도가 그 장소로 옮겨 가고 카드가 열린다. 숨은 상태의 버튼은 PlacesScreen이 그린다.
// 거리의 기준(내 위치 등)을 알면 줄마다 거리가 붙는다.
export function NearbySheet({
  view,
  size,
  note,
  attached = false,
  onToggle,
  onClose,
  onPick,
  onRetry,
}: {
  view: SheetView;
  size: "small" | "half" | "full";
  // 목록 아래에 붙는 한 줄(데이터 기준일, 예시 장소 안내)
  note: string | null;
  attached?: boolean;
  // 머리를 눌러 작게 ↔ 절반
  onToggle: () => void;
  // ✕: 시트를 숨긴다
  onClose: () => void;
  onPick: (place: Place) => void;
  onRetry: () => void;
}) {
  const body = view.body;
  // 목록·없음 어느 쪽이든 서버의 잘림 안내를 잃지 않는다
  const bodyNote = "note" in body ? body.note : null;
  return (
    <section
      className={attached ? styles.sheet + " " + styles.attached : styles.sheet}
      aria-label={attached ? "묶인 장소 목록" : "이 지역 장소 목록"}
      data-size={size}
      data-nearby-sheet=""
    >
      <button
        type="button"
        className={styles.head}
        aria-expanded={size !== "small"}
        onClick={onToggle}
      >
        <span className={styles.grab} aria-hidden="true" />
        <span className={styles.heading}>
          <span className={styles.title}>{view.title}</span>
          <span className={styles.summary} role="status">
            {view.summary}
          </span>
        </span>
      </button>

      <button
        type="button"
        className={styles.close}
        aria-label="목록 숨기기"
        onClick={onClose}
      >
        <Icon name="close" size={16} />
      </button>

      <div className={styles.body} aria-busy={body.kind === "loading"}>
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
            <p>위쪽 칩을 눌러 병원·미용·보호센터를 켤 수 있어요.</p>
          </div>
        )}

        {body.kind === "none" && (
          <div className={styles.message}>
            <strong>{body.text}</strong>
          </div>
        )}

        {body.kind === "rows" && (
          <ul className={styles.rows} aria-label="이 지역 장소">
            {(size === "small" ? body.rows.slice(0, 1) : body.rows).map(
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
                          <span>{place.name}</span>
                        </span>
                        <span className={styles.meta}>
                          {PLACE_STYLE[place.category].label} ·{" "}
                          {displayAddress(place.address) ?? "주소 정보 없음"}
                        </span>
                        {/* 배지는 이름 아래 줄에 둔다. 이름 옆에 두면 이름이 잘린다 */}
                        {open24h && (
                          <span className={styles.badge24}>{open24h}</span>
                        )}
                      </span>
                      {distance && (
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
