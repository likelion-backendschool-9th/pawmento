import type { ReactNode } from "react";
import { NavPetPortrait, type NavigationPet } from "../../shell/components/NavPetPortrait";
import s from "./FamilyOverview.module.css";

export function FamilyPage({ children }: { children: ReactNode }) {
  return (
    <div className={s.page}>
      <header className={s.heading}>
        <p className={s.label} lang="en">FAMILY</p>
        <h1>함께 기록하는 가족</h1>
      </header>
      {children}
    </div>
  );
}

export function FamilyMembers({ pet, count, children }: {
  pet?: NavigationPet;
  count: number;
  children: ReactNode;
}) {
  return (
    <section className={s.card} aria-label="가족 구성원">
      <div className={s.profile}>
        <NavPetPortrait pet={pet} className={s.portrait} />
        <h2>{pet?.name ?? "반려동물"}</h2>
        <span className={s.count}>{count}명</span>
      </div>
      {children}
    </section>
  );
}
