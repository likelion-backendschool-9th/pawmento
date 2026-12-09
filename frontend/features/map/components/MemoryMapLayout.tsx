import type { ReactNode } from "react";
import Image from "next/image";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { memoryMapArchiveLink, memoryMapLabels, type MemoryMapView } from "../utils/memoryMapTabs";
import { MemoryMapSwitch } from "./MemoryMapSwitch";
import styles from "./MemoryMapLayout.module.css";

export function MemoryMapLayout({ pet, view, panel, children }: {
  pet: { id: string; mode: string };
  view: MemoryMapView;
  panel: ReactNode;
  children?: ReactNode;
}) {
  const garden = pet.mode === "GARDEN";
  const labels = memoryMapLabels(pet.mode);
  const panelLabel = view === "walks" ? labels.walksPanel : labels.pinsPanel;
  return (
    <div className={styles.page}>
      <div className={styles.viewport}>
        <header className={styles.heading}>
          <p className={styles.eyebrow} lang="en">{labels.eyebrow}</p>
          <h1>{labels.title}</h1>
          <p className="visually-hidden">{labels.intro}</p>
        </header>
        <ArchiveNavigation petId={pet.id} active="map" mapLink={memoryMapArchiveLink(pet.id, pet.mode)} variant="underline" />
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
