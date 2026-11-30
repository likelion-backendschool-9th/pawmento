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
            <span className={s.navIcon} data-selected={active === link.key} aria-hidden="true">
              {active === link.key && <svg className={s.selectionMark} viewBox="0 0 40 40" width="36" height="36" focusable="false" data-mark={garden ? "flower" : "paw"}>
                {garden ? <>
                  {[0, 72, 144, 216, 288].map((angle) => <ellipse key={angle} cx="20" cy="10" rx="7" ry="9" transform={`rotate(${angle} 20 20)`} />)}
                  <circle cx="20" cy="20" r="9" />
                </> : <>
                  <ellipse cx="6" cy="12" rx="3.5" ry="4.5" transform="rotate(-25 6 12)" />
                  <ellipse cx="15" cy="6" rx="3.5" ry="5" transform="rotate(-10 15 6)" />
                  <ellipse cx="25" cy="6" rx="3.5" ry="5" transform="rotate(10 25 6)" />
                  <ellipse cx="34" cy="12" rx="3.5" ry="4.5" transform="rotate(25 34 12)" />
                  <path d="M9 29c0-6 5-14 11-14s11 8 11 14-6 9-11 6-11 3-11-6Z" />
                </>}
              </svg>}
              <span className={s.menuGlyph}><Icon name={link.icon} size={20} /></span>
            </span>
            <span>{link.label}</span>
          </Link>
        ))}
      </nav>
    </div>
  );
}
