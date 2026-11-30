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
              {active === link.key && <svg className={s.selectionMark} viewBox="0 0 40 40" width="44" height="44" aria-hidden="true" focusable="false" data-mark={garden ? "flower" : "paw"}>
                {garden ? <>
                  {[0, 72, 144, 216, 288].map((angle) => <ellipse key={angle} cx="20" cy="10" rx="7" ry="9" transform={`rotate(${angle} 20 20)`} />)}
                  <circle cx="20" cy="20" r="9" />
                </> : <g transform="rotate(-7 20 20)">
                  <ellipse cx="7" cy="14" rx="3.6" ry="5.2" transform="rotate(-30 7 14)" />
                  <ellipse cx="15" cy="7.8" rx="3.9" ry="5.6" transform="rotate(-10 15 7.8)" />
                  <ellipse cx="25" cy="7.8" rx="3.9" ry="5.6" transform="rotate(10 25 7.8)" />
                  <ellipse cx="33" cy="14" rx="3.6" ry="5.2" transform="rotate(30 33 14)" />
                  <path d="M20 17.4c-4.2 0-6.8 3.1-9.4 6.8-1.8 2.6-4.2 4.4-4.2 7.5 0 3.7 3 5.9 6.2 5.1l4.8-1.3c1.7-.5 3.5-.5 5.2 0l4.8 1.3c3.2.8 6.2-1.4 6.2-5.1 0-3.1-2.4-4.9-4.2-7.5-2.6-3.7-5.2-6.8-9.4-6.8Z" />
                </g>}
              </svg>}
            <span className={s.navIcon} aria-hidden="true">
              <span className={s.menuGlyph}><Icon name={link.icon} size={20} /></span>
            </span>
            <span>{link.label}</span>
          </Link>
        ))}
      </nav>
    </div>
  );
}
