"use client";

import Link from "next/link";
import { Icon } from "@/components/Icon";
import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import { datesEndingAt, seoulDate, weekdayLabel } from "@/features/map/utils/walkRecord";
import styles from "./HomeWalkLinks.module.css";

export function HomeWalkLinks({ petId, petName }: { petId: string; petName: string }) {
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
    <section className={styles.walk} aria-labelledby="home-walk-title">
      <div className={styles.card}>
        {current && current.count > 0 && <p className={styles.count}>이번 주 {current.count}번 걸었어요</p>}
        <h2 id="home-walk-title">{petName}와 함께 산책 갈까요?</h2>
        <Link className={styles.start} href={`${base}/walk`}><span aria-hidden="true" />산책하기</Link>
        <Link className={styles.history} href={`${base}/walks`}><Icon name="calendar" size={17} />산책 기록<Icon name="chevron" size={15} /></Link>
      </div>
    </section>
  );
}
