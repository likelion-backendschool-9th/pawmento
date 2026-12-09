import Link from "next/link";
import { Icon } from "@/components/Icon";
import { memoryMapTabs, type MemoryMapView } from "../utils/memoryMapTabs";
import styles from "./MapScreen.module.css";

// 기억의 정원에서 산책 기록과 추억 핀을 전환한다(#979-R1).
export function MemoryMapSwitch({ petId, view }: { petId: string; view: MemoryMapView }) {
  const tabs = memoryMapTabs(petId, "GARDEN");
  return (
    <nav className={`${styles.switch} ${styles.memorySwitch}`} aria-label="추억 지도 보기">
      {tabs.map((tab) => (
        <Link key={tab.view} href={tab.href} aria-current={view === tab.view ? "page" : undefined}>
          <Icon name={tab.view === "pins" ? "pin" : "route"} size={16} />{tab.label}
        </Link>
      ))}
    </nav>
  );
}
