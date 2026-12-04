"use client";
import Link from "next/link";
import Image from "next/image";
import { useState } from "react";
import { Photo } from "@/components/Photo";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import type { Pet } from "../../pet/types/Pet";
import { activeNavigation, appNavigation } from "../utils/navigation";
import s from "./SpaceShell.module.css";

export type ShellPet = Pick<Pet, "id" | "mode"> & Partial<Pick<Pet, "name" | "photoUrl">> & {
  profilePhoto?: { thumbnailUrl: string } | null;
};

function NavPortrait({ src }: { src?: string }) {
  const [failed, setFailed] = useState<string>();
  const reference = src?.startsWith("reference:") || src === "/images/bori.jpg";
  return <span className={s.homePortrait} aria-hidden="true">
    {reference ? <Photo src={src} alt="" /> : src && failed !== src
      ? <Image key={src} src={src} alt="" fill sizes="60px" unoptimized onError={() => setFailed(src)} />
      : <Icon name="heart" size={24} />}
  </span>;
}

export function SpaceShell({
  children,
  pet,
  route,
}: {
  children: React.ReactNode;
  pet?: ShellPet;
  route: string;
}) {
  const garden = pet?.mode === "GARDEN";
  const petalAngles = garden ? [0, 72, 144, 216, 288] : [45, 135, 225, 315];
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
            className={link.key === "home" ? s.homeLink : undefined}
            aria-label={link.key === "home" ? `${pet?.name ?? "우리 아이"}의 홈` : undefined}
          >
            {link.key === "home" ? <NavPortrait key={pet?.id ?? "unselected"} src={pet?.profilePhoto?.thumbnailUrl ?? pet?.photoUrl} /> : <>
            {active === link.key && (
              <svg className={s.selectionMark} viewBox="0 0 40 40" width={garden ? 44 : 50} height={garden ? 44 : 50} aria-hidden="true" focusable="false" data-mark={garden ? "flower" : "clover"}>
                {garden ? <>
                  {petalAngles.map((angle) => <ellipse key={angle} cx="20" cy="10" rx="7" ry="9" transform={`rotate(${angle} 20 20)`} />)}
                  <circle cx="20" cy="20" r="9" />
                </> : <g transform="rotate(-18 20 20)">
                  <path d="M20 20c-1 7 0 12 5 17" fill="none" stroke="var(--nav-mark-fill)" strokeWidth="1.8" strokeLinecap="round" />
                  {petalAngles.map((angle) => <path key={angle} data-leaf d="M20 19.3C18.7 17.4 12.6 13.4 12.6 8.1 12.6 3.3 17.8 2.1 20 8.1 22.2 2.1 27.4 3.3 27.4 8.1 27.4 13.4 21.3 17.4 20 19.3Z" transform={`rotate(${angle} 20 20)`} />)}
                </g>}
              </svg>
            )}
            <span className={s.navIcon} aria-hidden="true">
              <span className={s.menuGlyph}><Icon name={link.icon} size={20} /></span>
            </span>
            <span>{link.label}</span>
            </>}
          </Link>
        ))}
      </nav>
    </div>
  );
}
