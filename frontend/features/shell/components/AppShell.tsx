"use client";

import styles from "./AppShell.module.css";
import { SpaceShell, type ShellPet } from "./SpaceShell";
export function Shell({
  children,
  pet,
  route,
  bare = false,
}: {
  children: React.ReactNode;
  pet?: ShellPet;
  route: string;
  /** 일반 메뉴(더보기·하단 메뉴) 없이 보인다. 0마리 최초 설정과 확인 중인 화면에 쓴다(#626) */
  bare?: boolean;
}) {
  const garden = pet?.mode === "GARDEN";
  return (
    <div className={styles.app} data-mode={garden ? "GARDEN" : "ACTIVE"}>
      <SpaceShell
        pet={pet}
        route={route}
        bare={bare}
      >
        {children}
      </SpaceShell>
    </div>
  );
}
