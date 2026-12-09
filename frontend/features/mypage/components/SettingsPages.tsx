"use client";
import Link from "next/link";
import type { ReactNode } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import menuStyles from "./MoreScreen.module.css";
import s from "./SettingsPages.module.css";

export function SettingsPage({
  title,
  body,
  children,
}: {
  title: string;
  body?: string;
  children: ReactNode;
}) {
  return (
    <div className={s.page}>
      <Link href="/settings" className={s.back}>
        <span>
          <Icon name="chevron" size={16} />
        </span>
        설정
      </Link>
      <CollectionHeading title={title} body={body} />
      {children}
    </div>
  );
}
export function PoliciesScreen() {
  return (
    <div className={s.policiesPage}>
      <header>
        <p className={menuStyles.label} lang="en">TERMS &amp; POLICIES</p>
        <h1 className={menuStyles.title}>약관·정책</h1>
      </header>
      <section className={menuStyles.destinations} aria-label="약관·정책 메뉴">
        {[
          ["/terms/service", "서비스 이용약관"],
          ["/terms/privacy", "개인정보 수집·이용 동의"],
          ["/terms/location", "위치정보 이용약관"],
          ["/privacy-policy", "개인정보 처리방침"],
        ].map(([href, label]) => (
          <Link key={href} href={href}>
            <span>{label}</span>
            <Icon name="chevron" size={16} />
          </Link>
        ))}
      </section>
    </div>
  );
}
export function NoticesScreen() {
  const { sessionSource } = useApp();
  return (
    <SettingsPage title="공지사항" body="PawMento의 새로운 소식을 전해요.">
      {sessionSource === "demo" ? (
        <DemoNotices />
      ) : (
        <p className={s.empty}>공지사항 연결을 준비하고 있어요.</p>
      )}
    </SettingsPage>
  );
}
function DemoNotices() {
  const life = useLife();
  if (!life.state)
    return <LifeStatus loading={!life.error} error={life.error} />;
  const notices = life.state.notices.filter((notice) => notice.published);
  return notices.length ? (
    <div className={s.list}>
      {notices.map((notice) => (
        <details key={notice.id} className={s.notice}>
          <summary>
            <span>
              {notice.title}
              <time dateTime={notice.createdAt}>
                {notice.createdAt.slice(0, 10).replaceAll("-", ".")}
              </time>
            </span>
            <Icon name="chevron" size={16} />
          </summary>
          <p>{notice.body}</p>
        </details>
      ))}
    </div>
  ) : (
    <p className={s.empty}>등록된 공지가 없어요.</p>
  );
}
