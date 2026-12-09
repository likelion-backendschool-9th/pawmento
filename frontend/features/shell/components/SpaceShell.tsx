"use client";
import Link from "next/link";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import { WalkReturnBar } from "@/features/map/components/WalkReturnBar";
import { HomeProfileControl } from "./HomeProfileControl";
import type { NavigationPet } from "./NavPetPortrait";
import { appNavigation, shellLayout } from "../utils/navigation";
import s from "./SpaceShell.module.css";

export type ShellPet = NavigationPet;

export function SpaceShell({
  children,
  pet,
  route,
  bare = false,
}: {
  children: React.ReactNode;
  pet?: ShellPet;
  route: string;
  bare?: boolean;
}) {
  const garden = pet?.mode === "GARDEN";
  const petalAngles = garden ? [0, 72, 144, 216, 288] : [45, 135, 225, 315];
  // 정보 지도(#317-S1)와 산책하기는 지도가 머리글 아래부터 하단 메뉴 위까지 본문을 가득 채운다. 본문 여백만 없앤다
  const layout = shellLayout(route, pet?.id, pet?.mode);
  const active = layout.active;
  const immersive = garden && active === "home";
  const walkScreen = !bare && layout.walkScreen;
  const fillMap = layout.fillMap && (!layout.walkScreen || walkScreen);
  return (
    <div
      className={s.space}
      data-experience={garden ? "garden" : "daily"}
      data-immersive={immersive}
      data-fill-map={fillMap}
      data-bare={bare}
      data-walk-screen={walkScreen}
    >
      <div className={s.contentFrame}>
        <a className="skip-link" href="#main">
          본문으로 바로가기
        </a>
        <header className={s.header}>
          <Brand href="/home" />
          {!bare && <Link
            href="/settings"
            className={s.moreButton}
            aria-label="설정"
            aria-current={route === "/settings" ? "page" : undefined}
          >
            <Icon name="menu" size={22} />
          </Link>}
        </header>
        <main id="main" className={s.main} data-route={route}>
          {children}
        </main>
      </div>
      {/* 최초 설정·확인 중(bare)에는 일반 메뉴처럼 산책 돌아가기 표시도 열지 않는다(#626-S3) */}
      {!bare && !walkScreen && <WalkReturnBar pathname={route} />}
      {!bare && <nav className={s.bottomNav} aria-label="주요 메뉴">
        {appNavigation(pet?.id, pet?.mode).map((link) => link.key === "home"
          ? <HomeProfileControl key={link.key} pet={pet} active={active === "home"} /> : (
          <Link
            key={link.key}
            href={link.href}
            aria-current={active === link.key ? "page" : undefined}
          >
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
          </Link>
        ))}
      </nav>}
    </div>
  );
}
