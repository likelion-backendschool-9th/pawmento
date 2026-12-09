import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./HomeScreen.module.css";

export function HomePhotoExhibition({ petId, children }: { petId: string; children: ReactNode }) {
  return <section className={styles.gallery} aria-label="최근 사진">
    <header className={styles.galleryHeading}>
      <div>
        <span lang="en">OUR LITTLE EXHIBITION</span>
        <h2>사진 속에 머문, 우리의 계절</h2>
      </div>
      <Link href={`/pets/${petId}/diary`}>일기 펼쳐보기 <Icon name="chevron" size={14} /></Link>
    </header>
    <div className={styles.galleryGrid}>{children}</div>
  </section>;
}
