"use client";

import Link from "next/link";
import { Icon } from "@/components/Icon";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import { datesEndingAt, seoulDate, weekdayLabel } from "@/features/map/utils/walkRecord";
import home from "./HomeScreen.module.css";
import styles from "./HomeWalkLinks.module.css";

export function HomeWalkLinks({ petId }: { petId: string }) {
  const { dependencies, account } = useApp();
  const demo = isDemoAccount(account);
  const [summary, setSummary] = useState<{ petId: string; count: number } | null>(null);
  const base = `/pets/${petId}/map`;
  useEffect(() => {
    if (!account) return;
    let current = true;
    const today = seoulDate(Date.now());
    const days = ["월", "화", "수", "목", "금", "토", "일"];
    const week = datesEndingAt(today, days.indexOf(weekdayLabel(today)) + 1);
    void dependencies.walkHistory.listDays(petId, week, { sample: demo }).then(({ byDate, failed }) => {
      if (!current || failed.length > 0) return;
      const walks = Object.values(byDate).flatMap(({ walks }) => walks)
        .filter(({ status }) => status === "ENDED");
      setSummary({ petId, count: walks.length });
    }).catch(() => {});
    return () => { current = false; };
  }, [account, demo, dependencies, petId]);
  const current = summary?.petId === petId ? summary : null;

  return (
    <section className={home.homeSection} aria-labelledby="home-walk-title">
      <header className={home.sectionHeading}>
        <div>
          <span className={home.sectionEyebrow} lang="en">OUT FOR A WALK</span>
          <h2 id="home-walk-title">산책</h2>
        </div>
        <Link href={`${base}/walks`}>산책 기록 <Icon name="chevron" size={14} /></Link>
      </header>
      <div className={styles.details}>
        <div>
          {current && current.count > 0 && <p className={styles.count}>이번 주 {current.count}번 걸었어요</p>}
          <div className={home.homeActions}>
            <Link className={home.homePrimary} href={`${base}/walk`}>산책하기 <Icon name="arrow" size={15} /></Link>
          </div>
        </div>
        <span className={styles.illustration} aria-hidden="true" />
      </div>
    </section>
  );
}
