import type { ReactNode } from "react";
import Image from "next/image";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { DAILY_MEMORY_PINS_LABEL, MEMORY_MAP_TITLE, memoryMapEntryHref, memoryMapIntro, type MemoryMapView } from "../utils/memoryMapTabs";
import { MemoryMapSwitch } from "./MemoryMapSwitch";
import styles from "./MemoryMapLayout.module.css";

export function MemoryMapLayout({ pet, view, panel, children }: {
  pet: { id: string; mode: string };
  view: MemoryMapView;
  panel: ReactNode;
  children?: ReactNode;
}) {
  const garden = pet.mode === "GARDEN";
  const panelLabel = view === "walks" ? "산책 기록" : garden ? "기억 핀 지도" : DAILY_MEMORY_PINS_LABEL;
  return (
    <div className={styles.page}>
      <div className={styles.viewport}>
        <header className={styles.heading}>
          <p className={styles.eyebrow} lang="en">{garden ? "MEMORY MAP" : "MEMORY PINS"}</p>
          <h1>{garden ? MEMORY_MAP_TITLE : DAILY_MEMORY_PINS_LABEL}</h1>
          <p className="visually-hidden">{memoryMapIntro(pet.mode)}</p>
        </header>
        <ArchiveNavigation petId={pet.id} mode={pet.mode} active="map" mapHref={memoryMapEntryHref(pet.id, pet.mode)} variant="underline" />
        <section className={garden ? styles.panel : `${styles.panel} ${styles.paper}`} aria-label={panelLabel}>
          {garden && <MemoryMapSwitch petId={pet.id} view={view} />}
          {panel}
          {!garden && <span className={styles.pawPrints} aria-hidden="true">
            <Image src="/images/memory-map-paw-print.webp" alt="" width={55} height={55} loading="eager" unoptimized />
            <Image src="/images/memory-map-paw-print.webp" alt="" width={47} height={47} loading="eager" unoptimized />
          </span>}
        </section>
      </div>
      <div className={styles.content}>{children}</div>
    </div>
  );
}
