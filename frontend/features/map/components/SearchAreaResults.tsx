import { Icon } from "@/components/Icon";
import type { SearchArea } from "../types/Place";
import { searchAreaDetails, stationLineColors } from "../utils/searchAreaPresentation";
import styles from "./SearchAreaResults.module.css";

export function PlaceSearchHeading({ inSheet }: { inSheet?: boolean }) {
  const Heading = inSheet ? "h3" : "h2";
  return (
    <Heading className={styles.heading}>
      <Icon name="search" size={16} />
      장소
    </Heading>
  );
}

const groups = [
  { type: "STATION", title: "지하철역" },
  { type: "REGION", title: "행정구역" },
] as const;

export function SearchAreaResults({ areas, onPick, disabled, inSheet }: {
  areas: SearchArea[];
  onPick: (area: SearchArea) => void;
  disabled?: boolean;
  inSheet?: boolean;
}) {
  const Heading = inSheet ? "h3" : "h2";
  return groups.map(({ type, title }) => {
    const candidates = areas.filter((area) => area.type === type);
    if (!candidates.length) return null;
    return (
      <section key={type} className={styles.group} aria-label={title} data-kind={type}>
        <Heading className={styles.heading}>
          {type === "STATION" ? (
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
              <rect x="5" y="3" width="14" height="15" rx="3" />
              <path d="M5 11h14M9 18l-3 3m9-3 3 3M9 15h.01M15 15h.01" strokeLinecap="round" />
            </svg>
          ) : <Icon name="pin" size={16} />}
          {title}
        </Heading>
        <ul className={styles.rows}>
          {candidates.map((area) => {
            const { locality, lines } = searchAreaDetails(area);
            return (
              <li key={JSON.stringify([area.name, area.latitude, area.longitude])}>
                <button type="button" className={styles.row} disabled={disabled} onClick={() => onPick(area)}>
                  <span className={styles.name}>
                    {area.name}
                    {lines.map((line) => <span className={styles.line} style={stationLineColors(line)} key={line}>{line}</span>)}
                  </span>
                  {locality && <span className={styles.locality}>{locality}</span>}
                </button>
              </li>
            );
          })}
        </ul>
      </section>
    );
  });
}
