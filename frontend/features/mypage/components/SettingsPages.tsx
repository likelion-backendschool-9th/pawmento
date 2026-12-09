"use client";
import Link from "next/link";
import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { CollectionHeading } from "@/components/CollectionHeading";
import { useLife } from "@/features/shell/hooks/useLife";
import { LifeStatus } from "@/features/shell/components/LifeUi";
import { LEGAL_CONTACT_EMAIL } from "@/features/legal/legalDocument";
import {
  EMPTY_NOTICE_LIST,
  formatNoticeDate,
  formatNoticeTime,
  NoticeListLoader,
  type NoticeList,
} from "@/features/notice/utils/noticeList";
import { LOCATION_WITHDRAWAL_OPEN, LOCATION_WITHDRAWAL_QUERY } from "@/features/inquiry/utils/inquiryForm";
import {
  locationWithdrawalMailto,
  LOCATION_WITHDRAWAL_DAYS,
} from "../utils/locationWithdrawalMail";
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
      {LOCATION_WITHDRAWAL_OPEN ? <InquiryWithdrawalCard /> : <MailWithdrawalCard />}
    </SettingsPage>
  );
}
// 위치정보 이용약관 제8조 ①: 철회는 문의하기로 요청한다. 위치 철회 유형을 골라 둔 채 연다 (#956-R6)
function InquiryWithdrawalCard() {
  return (
    <section className={s.installPanel}>
      <h2>위치정보 동의 철회</h2>
      <p>
        위치정보 이용 동의 철회는 문의하기로 요청할 수 있어요. 받은 날부터{" "}
        {LOCATION_WITHDRAWAL_DAYS}일 안에 처리하고 내 문의 내역에서 알려
        드려요.
      </p>
      <Link className={s.primaryButton} href={`/inquiry?category=${LOCATION_WITHDRAWAL_QUERY}`}>
        <Icon name="mail" size={16} />
        문의하기로 철회 요청하기
      </Link>
    </section>
  );
}

// 문의하기 접수를 열기 전에는 지금처럼 제2조의 문의처로 메일을 보낸다 (#828-S6, PR #1011 리뷰)
function MailWithdrawalCard() {
  const [eraseStoredLocations, setEraseStoredLocations] = useState(false);
  return (
    <section className={s.installPanel}>
      <h2>위치정보 동의 철회</h2>
      <p>
        위치정보 이용 동의 철회는 메일로 요청할 수 있어요. 가입한 이메일로
        보내 주시면 받은 날부터 {LOCATION_WITHDRAWAL_DAYS}일 안에 처리하고
        답장드려요.
      </p>
      <label className={s.supportingText}>
        <input
          type="checkbox"
          checked={eraseStoredLocations}
          onChange={(event) => setEraseStoredLocations(event.target.checked)}
        />{" "}
        저장된 위치도 지워 주세요
      </label>
      <button
        className={s.primaryButton}
        type="button"
        onClick={() =>
          window.location.assign(
            locationWithdrawalMailto(
              LEGAL_CONTACT_EMAIL,
              eraseStoredLocations,
            ),
          )
        }
      >
        <Icon name="mail" size={16} />
        메일 앱으로 철회 요청하기
      </button>
    </section>
  );
}
export function NoticesScreen() {
  const { sessionSource } = useApp();
  return (
    <SettingsPage title="공지사항" body="PawMento의 새로운 소식을 전해요.">
      {sessionSource === "demo" ? <DemoNotices /> : <ServerNotices />}
    </SettingsPage>
  );
}
// 서버 공지 목록 (#1065-R7). 최신순 20건씩 읽고, 누르면 그 자리에서 펼친다. 내용은 글자 그대로 보인다
function ServerNotices() {
  const app = useApp();
  const router = useRouter();
  const api = app.dependencies.notices;
  const [list, setList] = useState<NoticeList>(EMPTY_NOTICE_LIST);
  const toLogin = useCallback(() => {
    const here = window.location.pathname + window.location.search;
    router.replace(`/sign-in?returnTo=${encodeURIComponent(here)}`);
  }, [router]);
  const loader = useMemo(
    () => new NoticeListLoader((cursor, signal) => api.list(cursor, signal), setList, toLogin),
    [api, toLogin],
  );
  useEffect(() => {
    void loader.first();
    return () => loader.cancel();
  }, [loader]);

  if (!list.loaded && list.loading) return <p className={s.empty}>공지사항을 불러오고 있어요.</p>;
  const retry = (
    <p className={s.empty} role="alert">
      {list.error}{" "}
      <button type="button" className={s.retry} onClick={() => void loader.retry(list)}>
        다시 시도
      </button>
    </p>
  );
  if (!list.loaded) return list.error ? retry : null;
  if (!list.items.length) return <p className={s.empty}>아직 공지가 없어요.</p>;
  return (
    <>
      <div className={s.list}>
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
      {list.error
        ? retry
        : list.nextCursor !== null && (
            <button
              type="button"
              className={s.more}
              disabled={list.loading}
              onClick={() => list.nextCursor !== null && void loader.more(list.nextCursor)}
            >
              {list.loading ? "불러오는 중…" : "더 보기"}
            </button>
          )}
    </>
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
