"use client";

import styles from "./AppShell.module.css";
import { SpaceShell, type ShellPet } from "./SpaceShell";
export function Shell({
  children,
  pet,
  route,
}: {
  children: React.ReactNode;
  pet?: ShellPet;
  route: string;
}) {
  const garden = pet?.mode === "GARDEN";
  return (
    <div className={styles.app} data-mode={garden ? "GARDEN" : "ACTIVE"}>
      <SpaceShell
        pet={pet}
        route={route}
      >
        {children}
      </SpaceShell>
    </div>
  );
}
