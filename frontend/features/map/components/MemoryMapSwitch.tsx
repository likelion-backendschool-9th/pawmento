import Link from "next/link";
import { Icon } from "@/components/Icon";
import { memoryMapTabs, type MemoryMapView } from "../utils/memoryMapTabs";
import styles from "./MapScreen.module.css";

// 다이어리 → 지도 안의 칸(#979-R1). 일반 모드는 누를 곳 없이 "기억 핀" 제목 하나만 보인다.
// 기억의 정원은 "산책 기록 / 추억 핀"을 오가며 예전 산책을 여기서 본다
export function MemoryMapSwitch({ petId, mode, view }: { petId: string; mode: string; view: MemoryMapView }) {
  const tabs = memoryMapTabs(petId, mode);
  if (tabs.length === 1) {
    return <h2 className={styles.switchLabel}><Icon name="pin" size={16} />{tabs[0].label}</h2>;
  }
  return (
    <nav className={styles.switch} aria-label="추억 지도 보기">
      {tabs.map((tab) => (
        <Link key={tab.view} href={tab.href} aria-current={view === tab.view ? "page" : undefined}>
          <Icon name={tab.view === "pins" ? "pin" : "route"} size={16} />{tab.label}
        </Link>
      ))}
    </nav>
  );
}
