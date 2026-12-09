"use client";
import Link from "next/link";
import Image from "next/image";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { MorePetsCard, useMoreSelectedPet } from "./MorePetsCard";
import { moreMenus } from "../utils/moreMenus";
import s from "./MoreScreen.module.css";

export function MoreScreen() {
  const app = useApp();
  const account = app.account!;
  const pet = useMoreSelectedPet();
  const menus = moreMenus({ admin: account.role === "ADMIN", mode: pet?.mode });
  return (
    <div className={s.page}>
      <header>
        <p className={s.label} lang="en">SETTINGS</p>
        <h1 className={s.title}>설정</h1>
      </header>
      <MorePetsCard />
      <section className={s.destinations} aria-label="설정 메뉴">
        {menus.map((menu) => (
          <Link key={menu.href} href={menu.href}>
            <Icon name={menu.icon} size={20} />
            <span>{menu.label}</span>
            <Icon name="chevron" size={16} />
          </Link>
        ))}
      </section>
      <Image
        src="/images/developer-lineup.png"
        alt="PawMento 개발자들의 대표 캐릭터: 샴고양이, 고슴도치, 초록 뱀, 왕관앵무, 친칠라"
        width={2160}
        height={720}
        sizes="(max-width: 480px) calc(100vw - 36px), 444px"
        className={s.developerLineup}
      />
    </div>
  );
}
