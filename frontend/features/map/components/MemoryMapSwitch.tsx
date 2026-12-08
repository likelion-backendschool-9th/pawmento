import Link from "next/link";
import { Icon } from "@/components/Icon";
import styles from "./MapScreen.module.css";

// 다이어리 → 지도 안의 두 칸 전환(#967-S1). 추억 핀과 산책 기록을 한 지도에 겹치지 않고 오간다.
// 기억의 정원 모드는 홈에 산책이 없어 예전 산책을 여기서만 본다
export function MemoryMapSwitch({ petId, view }: { petId: string; view: "pins" | "walks" }) {
  const root = `/pets/${petId}/map`;
  return (
    <nav className={styles.switch} aria-label="추억 지도 보기">
      <Link href={root} aria-current={view === "pins" ? "page" : undefined}><Icon name="pin" size={16} />추억 핀</Link>
      <Link href={`${root}/walks`} aria-current={view === "walks" ? "page" : undefined}><Icon name="route" size={16} />산책 기록</Link>
    </nav>
  );
}
