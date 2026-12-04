import Link from "next/link";
import { Icon } from "@/components/Icon";
import styles from "./MapScreen.module.css";

export function ServerMapNavigation({ petId, view, historyDate }: { petId: string; view: "outing" | "walks" | "pins"; historyDate?: string | null }) {
  const root = `/pets/${petId}/map`;
  return (
    <nav className={styles.switch} aria-label="지도 보기">
      <Link href={`${root}/walk`} aria-current={view === "outing" ? "page" : undefined}><Icon name="paw" size={16} />산책가기</Link>
      <Link href={historyDate ? `${root}/walks/${historyDate}` : `${root}/walks`} aria-current={view === "walks" ? "page" : undefined}><Icon name="route" size={16} />산책기록</Link>
      <Link href={root} aria-current={view === "pins" ? "page" : undefined}><Icon name="pin" size={16} />기억핀</Link>
    </nav>
  );
}
