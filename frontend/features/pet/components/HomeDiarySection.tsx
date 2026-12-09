import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./HomeScreen.module.css";
import section from "./HomeSection.module.css";

export function HomeDiarySection({ petId, prints, children }: { petId: string; prints?: ReactNode; children?: ReactNode }) {
  return <section className={section.palette} aria-label="다이어리">
    <header className={`${section.heading} ${styles.galleryHeading}`}>
      <div>
        {prints && <span className={section.eyebrow} lang="en">OUR LITTLE EXHIBITION</span>}
        <h2>{prints ? "사진 속에 머문, 우리의 계절" : "다이어리"}</h2>
      </div>
      <Link href={`/pets/${petId}/diary`}>일기 펼쳐보기 <Icon name="chevron" size={14} /></Link>
    </header>
    {prints ? <div className={styles.galleryGrid}>{prints}</div>
      : children ?? <p className={styles.diaryStatus}>사진이 담긴 일기는 아직 없어요.</p>}
  </section>;
}
