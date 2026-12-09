"use client";
import Link from "next/link";
import { useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { useLoginRedirect } from "@/features/community/hooks/usePosts";
import {
  EMPTY_NOTICE_LIST,
  formatNoticeDate,
  formatNoticeTime,
  NoticeListLoader,
  type NoticeList,
} from "@/features/notice/utils/noticeList";
import { SettingsHeading } from "./SettingsHeading";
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
export function SettingsSection({
  label,
  title,
  children,
}: {
  label: string;
  title: string;
  children: ReactNode;
}) {
  return (
    <div className={s.settingsSection}>
      <SettingsHeading label={label} title={title} />
      {children}
    </div>
  );
}

export function PoliciesScreen() {
  return (
    <SettingsSection label="TERMS & POLICIES" title="약관·정책">
      <section className={s.policyLinks} aria-label="약관·정책 메뉴">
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
    </SettingsSection>
  );
}
export function NoticesScreen() {
  const { sessionSource } = useApp();
  return (
    <SettingsSection label="NOTICES" title="공지사항">
      {sessionSource === "demo" ? <DemoNotices /> : <ServerNotices />}
    </SettingsSection>
  );
}
// 서버 공지 목록 (#1065-R7). 최신순 20건씩 읽고, 누르면 그 자리에서 펼친다. 내용은 글자 그대로 보인다
function ServerNotices() {
  const app = useApp();
  const api = app.dependencies.notices;
  const [list, setList] = useState<NoticeList>(EMPTY_NOTICE_LIST);
  const nextPage = useRef<HTMLDivElement>(null);
  const { nextCursor, loading, error } = list;
  // 401이면 지금 주소를 returnTo로 붙여 로그인 화면으로 보낸다. 피드 화면과 같은 훅을 쓴다 (PR #1086 리뷰)
  const toLogin = useLoginRedirect();
  const loader = useMemo(
    () => new NoticeListLoader((cursor, signal) => api.list(cursor, signal), setList, toLogin),
    [api, toLogin],
  );
  useEffect(() => {
    void loader.first();
    return () => loader.cancel();
  }, [loader]);

  useEffect(() => {
    if (nextCursor === null || loading || error || !nextPage.current) return;

    let active = true;
    const observer = new IntersectionObserver(([entry]) => {
      if (!active || !entry.isIntersecting) return;
      active = false;
      observer.disconnect();
      void loader.more(nextCursor);
    }, { rootMargin: "0px 0px 160px" });
    observer.observe(nextPage.current);
    return () => {
      active = false;
      observer.disconnect();
    };
  }, [loader, nextCursor, loading, error]);

  if (!list.loaded && list.loading) return <p className={s.noticeStatus} role="status">공지사항을 불러오고 있어요.</p>;
  const retry = (
    <p className={s.noticeStatus} role="alert">
      {list.error}
      <button type="button" className={s.retry} onClick={() => void loader.retry(list)}>
        다시 시도
      </button>
    </p>
  );
  if (!list.loaded) return list.error ? retry : null;
  if (!list.items.length && nextCursor === null) return <p className={s.noticeStatus}>아직 공지가 없어요.</p>;
  return (
    <>
      <div className={s.noticeList}>
        {list.items.map((notice) => (
          <details key={notice.noticeId} className={s.notice}>
            <summary>
              <span>
                {notice.title}
                <time dateTime={notice.createdAt}>
                  {formatNoticeDate(notice.createdAt)}
                  {notice.updatedAt && " · 수정됨"}
                </time>
              </span>
              <Icon name="chevron" size={16} />
            </summary>
            <p className={s.noticeTimes}>
              등록 <time dateTime={notice.createdAt}>{formatNoticeTime(notice.createdAt)}</time>
              {notice.updatedAt && (
                <>
                  {" · "}수정 <time dateTime={notice.updatedAt}>{formatNoticeTime(notice.updatedAt)}</time>
                </>
              )}
            </p>
            <p>{notice.body}</p>
          </details>
        ))}
      </div>
      {error
        ? retry
        : loading
          ? <p className={s.noticeStatus} role="status">공지사항을 불러오고 있어요.</p>
          : nextCursor !== null && <div className={s.noticeListEnd} ref={nextPage} aria-hidden="true" />}
    </>
  );
}

function DemoNotices() {
  const life = useLife();
  if (!life.state)
    return <LifeStatus loading={!life.error} error={life.error} />;
  const notices = life.state.notices.filter((notice) => notice.published);
  return notices.length ? (
    <div className={s.noticeList}>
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
    <p className={s.noticeStatus}>등록된 공지가 없어요.</p>
  );
}
