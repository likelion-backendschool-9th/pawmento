"use client";
import Link from "next/link";
import { useState, type ReactNode } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { LEGAL_CONTACT_EMAIL } from "@/features/legal/legalDocument";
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
      <Link href="/more" className={s.back}>
        <span>
          <Icon name="chevron" size={16} />
        </span>
        더보기
      </Link>
      <CollectionHeading title={title} body={body} />
      {children}
    </div>
  );
}
export function PoliciesScreen() {
  return (
    <SettingsPage title="약관·정책" body="PawMento의 이용 안내를 확인해요.">
      <div className={s.list}>
        {[
          ["/terms/service", "서비스 이용약관"],
          ["/terms/privacy", "개인정보 수집·이용 동의"],
          ["/terms/location", "위치정보 이용약관"],
          ["/privacy-policy", "개인정보 처리방침"],
        ].map(([href, label]) => (
          <Link key={href} href={href} className={s.row}>
            <span>{label}</span>
            <Icon name="chevron" size={16} />
          </Link>
        ))}
      </div>
    </SettingsPage>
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

export function InquiryScreen() {
  const [category, setCategory] = useState("서비스 이용");
  const [title, setTitle] = useState("");
  const [message, setMessage] = useState("");
  return (
    <SettingsPage
      title="문의하기"
      body="궁금한 점이나 불편했던 점을 들려주세요."
    >
      <form
        className={s.inquiryForm}
        onSubmit={(event) => {
          event.preventDefault();
          if (!title.trim() || !message.trim()) return;
          const subject = encodeURIComponent(
            `[PawMento · ${category}] ${title.trim()}`,
          );
          window.location.assign(
            `mailto:${LEGAL_CONTACT_EMAIL}?subject=${subject}&body=${encodeURIComponent(message.trim())}`,
          );
        }}
      >
        <label>
          문의 유형
          <select
            value={category}
            onChange={(event) => setCategory(event.target.value)}
          >
            {["서비스 이용", "오류 제보", "계정·로그인", "기타"].map((item) => (
              <option key={item}>{item}</option>
            ))}
          </select>
        </label>
        <label>
          제목
          <input
            value={title}
            maxLength={100}
            required
            onChange={(event) => setTitle(event.target.value)}
            placeholder="문의 제목을 입력해 주세요."
          />
        </label>
        <label>
          문의 내용
          <textarea
            value={message}
            maxLength={2000}
            required
            rows={6}
            onChange={(event) => setMessage(event.target.value)}
            placeholder="어떤 도움이 필요하신가요?"
          />
          <small>{message.length} / 2,000</small>
        </label>
        <p className={s.inquiryRecipient}>
          <Icon name="mail" size={14} />
          {LEGAL_CONTACT_EMAIL}
        </p>
        <button
          className={s.primaryButton}
          type="submit"
          disabled={!title.trim() || !message.trim()}
        >
          <Icon name="mail" size={18} />
          메일 앱으로 문의하기
        </button>
        <p className={s.inquiryHint}>
          메일 앱이 열리면 내용을 확인하고 전송해 주세요.
        </p>
      </form>
    </SettingsPage>
  );
}
