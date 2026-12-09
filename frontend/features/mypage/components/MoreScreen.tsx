"use client";
import Link from "next/link";
import Image from "next/image";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { PageHeading } from "@/features/shell/components/WorkspaceUi";
import { MorePetsCard, useMoreSelectedPet } from "./MorePetsCard";
import { SuspensionNoticeCard } from "./SuspensionNoticeCard";
import { moreMenus } from "../utils/moreMenus";
import s from "./MoreScreen.module.css";

export function MoreScreen() {
  const app = useApp();
  const account = app.account!;
  const pet = useMoreSelectedPet();
  const menus = moreMenus({ admin: account.role === "ADMIN", mode: pet?.mode });
  return (
    <div className={s.page}>
      <PageHeading
        title="더보기"
        body="우리의 기록과 함께하는 공간을 관리해요."
      />
      {/* 이용 정지 중이면 사유와 기간, 이의 신청 경로를 보인다 (#1017-R7) */}
      <SuspensionNoticeCard suspension={account.suspension} />
      <MorePetsCard />
      <section className="profile-destinations" aria-label="더보기 메뉴">
        {menus.map((menu) => (
          <Link key={menu.href} href={menu.href}>
            <Icon name={menu.icon} size={20} />
            <span>{menu.label}</span>
            <Icon name="chevron" size={16} />
          </Link>
        ))}
      </section>
      <div className={s.developers}>
        <Image
          src="/images/developer-lineup.png"
          alt="PawMento 개발자들의 대표 캐릭터: 샴고양이, 고슴도치, 초록 뱀, 왕관앵무, 친칠라"
          width={2160}
          height={720}
          sizes="(max-width: 480px) calc(100vw - 36px), 444px"
          className={s.developerLineup}
        />
      </div>
    </div>
  );
}
