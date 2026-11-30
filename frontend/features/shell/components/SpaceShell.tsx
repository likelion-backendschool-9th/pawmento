"use client";
import Link from "next/link";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import type { Pet } from "../../pet/types/Pet";
import { activeNavigation, appNavigation } from "../utils/navigation";
import s from "./SpaceShell.module.css";

export function SpaceShell({
  children,
  pet,
  route,
}: {
  children: React.ReactNode;
  pet?: Pet;
  route: string;
}) {
  const garden = pet?.mode === "GARDEN";
  const active = activeNavigation(route, pet?.id);
  const immersive = garden && active === "home";
  // 정보 지도(#317-S1)는 지도가 머리글 아래부터 하단 메뉴 위까지 본문을 가득 채운다. 본문 여백만 없앤다
  const fillMap = active === "places";
  return (
    <div
      className={s.space}
      data-experience={garden ? "garden" : "daily"}
      data-immersive={immersive}
      data-fill-map={fillMap}
    >
      <div className={s.contentFrame}>
        <a className="skip-link" href="#main">
          본문으로 바로가기
        </a>
        <header className={s.header}>
          <Brand href="/home" />
          <Link
            href="/more"
            className={s.moreButton}
            aria-label="더보기"
            aria-current={route === "/more" ? "page" : undefined}
          >
            <Icon name="menu" size={22} />
          </Link>
        </header>
        <main id="main" className={s.main}>
          {children}
        </main>
      </div>
      <nav className={s.bottomNav} aria-label="주요 메뉴">
        {appNavigation(pet?.id, pet?.mode).map((link) => (
          <Link
            key={link.key}
            href={link.href}
            aria-current={active === link.key ? "page" : undefined}
          >
            <Icon name={link.icon} size={22} />
            <span>{link.label}</span>
          </Link>
        ))}
      </nav>
    </div>
  );
}
