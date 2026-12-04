"use client";

import Link from "next/link";
import { Icon } from "@/components/Icon";
import { useActiveWalk } from "../hooks/WalkSessionProvider";
import { walkReturnBar } from "../utils/walkReturnBar";
import styles from "./WalkReturnBar.module.css";

export function WalkReturnBar({ pathname }: { pathname: string }) {
  const active = useActiveWalk();
  const walk = walkReturnBar(pathname, active);
  if (!walk) return null;

  return (
    <aside className={styles.bar} data-walk-return aria-label="진행 중인 산책">
      <span className={styles.illustration} aria-hidden="true" />
      <div className={styles.details}>
        <p className={styles.name} title={walk.name}><span>{walk.name}</span> 산책 중</p>
        <div className={styles.metrics}>
          <span><span className="visually-hidden">거리 </span>{walk.distance}</span>
          <span aria-hidden="true">·</span>
          <span role="timer" aria-live="off" aria-label={`산책 시간 ${walk.duration}`}>{walk.duration}</span>
        </div>
      </div>
      <Link
        className={styles.action}
        href={walk.href}
        aria-label={`돌아가기 · ${walk.name} 산책`}
        onNavigate={(event) => {
          if (pathname !== walk.href || !active?.openOuting) return;
          event.preventDefault();
          active.openOuting();
        }}
      >
        돌아가기 <Icon name="chevron" size={16} />
      </Link>
    </aside>
  );
}
