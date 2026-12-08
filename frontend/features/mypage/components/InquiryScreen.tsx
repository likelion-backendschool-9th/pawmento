"use client";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import type { MyInquiry } from "@/features/inquiry/api/inquiryApi";
import {
  CLOSED_INQUIRY_NOTICE,
  formatInquiryTime,
  memberInquiryCategories,
  INQUIRY_CONTENT_MAX,
  INQUIRY_STATUS_LABELS,
  INQUIRY_TITLE_MAX,
  inquiryCategoryLabel,
  inquiryDraftProblem,
  inquiryFailure,
  inquiryLength,
  isLocationWithdrawal,
  titleForCategory,
  type InquiryCategory,
} from "@/features/inquiry/utils/inquiryForm";
import { LOCATION_WITHDRAWAL_DAYS } from "../utils/locationWithdrawalMail";
import {
  EMPTY_INQUIRY_HISTORY,
  InquiryHistoryLoader,
  needsFirstInquiryPage,
  type InquiryHistory as History,
} from "@/features/inquiry/utils/inquiryHistory";
import { SettingsPage } from "./SettingsPages";
import settings from "./SettingsPages.module.css";
import s from "./InquiryScreen.module.css";

type Tab = "write" | "history";

// 문의하기와 내 문의 내역 (#956-R1·R2). 서버 세션에서만 보내고 읽는다. 데모 계정은 서버에 회원이 없어 보내지 않는다.
// 약관·정책 화면의 철회 카드는 위치 철회 유형을 골라 둔 채 연다 (#956-R6)
export function InquiryScreen({ initialCategory = "SERVICE" }: { initialCategory?: InquiryCategory }) {
  const app = useApp();
  const router = useRouter();
  const server = app.sessionSource === "http";
  const api = app.dependencies.inquiries;
  const [tab, setTab] = useState<Tab>("write");
  const [category, setCategory] = useState<InquiryCategory>(initialCategory);
  const [title, setTitle] = useState(() => titleForCategory(initialCategory, ""));
  // 저장된 위치도 지울지. 기본은 꺼져 있다 (#956-R6)
  const [eraseStoredLocations, setEraseStoredLocations] = useState(false);
  const withdrawal = isLocationWithdrawal(category);
  const [content, setContent] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState("");
  const [history, setHistory] = useState<History>(EMPTY_INQUIRY_HISTORY);
  const [opened, setOpened] = useState<string | null>(null);

  const toLogin = useCallback(() => {
    const here = window.location.pathname + window.location.search;
    router.replace(`/sign-in?returnTo=${encodeURIComponent(here)}`);
  }, [router]);

  // 첫 페이지와 "더 보기"를 같은 순서로 읽는다. 목록을 비우면 진행 중인 조회를 끊고 늦게 온 응답은 버린다 (#956-S1)
  const loader = useMemo(
    () =>
      new InquiryHistoryLoader(
        (page, signal) => api.listMine(page, signal),
        setHistory,
        (cause) => {
          const failure = inquiryFailure(cause, "문의 내역을 불러오지 못했어요.");
          if (failure.kind === "login-required") {
            toLogin();
            return null;
          }
          return failure.message;
        },
      ),
    [api, toLogin],
  );
  useEffect(() => () => loader.cancel(), [loader]);

  // 내역 탭을 처음 열어 목록이 비었으면(page -1) 첫 페이지를 읽는다. 읽기 시작하면 loading이 켜져 다시 부르지 않는다.
  // 보내기 성공과 첫 페이지 다시 시도는 이 effect를 기다리지 않고 restartHistory()가 바로 다시 읽는다
  const needsFirstPage = server && tab === "history" && needsFirstInquiryPage(history);
  useEffect(() => {
    if (needsFirstPage) void loader.first();
  }, [needsFirstPage, loader]);

  // 진행 중인 조회를 끊고 첫 페이지를 새로 읽는다. 저장 전에 시작한 조회의 늦은 응답은 버린다 (#956-S1)
  function restartHistory() {
    void loader.restart();
  }

  function loadMore() {
    void loader.more(history.page + 1);
  }

  const draft = { category, title, content, eraseStoredLocations };
  const problem = inquiryDraftProblem(draft);

  async function submit() {
    if (!server || submitting) return;
    if (problem) {
      setFormError(problem);
      return;
    }
    setSubmitting(true);
    setFormError("");
    try {
      const created = await api.submit(draft);
      setTitle("");
      setContent("");
      setCategory("SERVICE");
      setEraseStoredLocations(false);
      setOpened(created.inquiryId);
      setTab("history");
      restartHistory();
      app.notify("문의를 보냈어요.");
    } catch (cause) {
      // 입력은 그대로 두어 같은 유형·제목·내용으로 다시 보낼 수 있다 (#956-S6)
      const failure = inquiryFailure(cause, "문의를 보내지 못했어요. 잠시 뒤 다시 보내 주세요.");
      if (failure.kind === "login-required") return toLogin();
      setFormError(failure.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <SettingsPage title="문의하기" body="궁금한 점이나 불편했던 점을 들려주세요.">
      <div className={s.tabs} role="tablist" aria-label="문의하기">
        {(
          [
            ["write", "문의 보내기"],
            ["history", "내 문의 내역"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={tab === value}
            className={tab === value ? s.activeTab : s.tab}
            onClick={() => setTab(value)}
          >
            {label}
          </button>
        ))}
      </div>
      {tab === "write" ? (
        <form
          className={settings.inquiryForm}
          onSubmit={(event) => {
            event.preventDefault();
            void submit();
          }}
        >
          <label>
            문의 유형
            <select
              value={category}
              disabled={submitting}
              onChange={(event) => {
                const next = event.target.value as InquiryCategory;
                setCategory(next);
                setTitle((current) => titleForCategory(next, current));
              }}
            >
              {memberInquiryCategories().map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            제목
            <input
              value={title}
              disabled={submitting}
              onChange={(event) => setTitle(event.target.value)}
              placeholder="문의 제목을 입력해 주세요."
            />
            <small>
              {inquiryLength(title)} / {INQUIRY_TITLE_MAX}
            </small>
          </label>
          {withdrawal && (
            <div className={s.withdrawal}>
              <label className={s.check}>
                <input
                  type="checkbox"
                  checked={eraseStoredLocations}
                  disabled={submitting}
                  onChange={(event) => setEraseStoredLocations(event.target.checked)}
                />
                저장된 위치도 지워 주세요
              </label>
              {/* 위치정보 이용약관 제8조 ①·③·④ (#956-R6) */}
              <ul>
                <li>철회하면 산책 기록, 다이어리 위치, 내 위치 같은 위치 기능만 쓸 수 없고 다른 기능은 그대로 쓸 수 있어요.</li>
                <li>저장된 위치도 지우면 다이어리와 사진의 위치·장소 이름과 산책 기록을 지워요. 다이어리 글과 사진은 남아요.</li>
                <li>받은 날부터 {LOCATION_WITHDRAWAL_DAYS}일 안에 처리하고 내 문의 내역에서 알려 드려요.</li>
              </ul>
            </div>
          )}
          <label>
            {withdrawal ? "문의 내용 (선택)" : "문의 내용"}
            <textarea
              value={content}
              disabled={submitting}
              rows={6}
              onChange={(event) => setContent(event.target.value)}
              placeholder={withdrawal ? "더 전하고 싶은 내용이 있으면 적어 주세요." : "어떤 도움이 필요하신가요?"}
            />
            <small>
              {inquiryLength(content).toLocaleString("ko-KR")} / {INQUIRY_CONTENT_MAX.toLocaleString("ko-KR")}
            </small>
          </label>
          {formError && (
            <p className={s.error} role="alert">
              {formError}
            </p>
          )}
          <button
            className={settings.primaryButton}
            type="submit"
            disabled={!server || submitting || Boolean(problem)}
          >
            <Icon name="mail" size={18} />
            {submitting ? "보내는 중…" : formError ? "다시 보내기" : "문의 보내기"}
          </button>
          <p className={settings.inquiryHint}>
            {server
              ? "보낸 문의와 답변은 내 문의 내역에서 볼 수 있어요."
              : "데모 계정에서는 문의를 보낼 수 없어요. 가입한 계정으로 로그인해 주세요."}
          </p>
        </form>
      ) : !server ? (
        <p className={settings.empty}>데모 계정에서는 문의 내역이 없어요.</p>
      ) : (
        <InquiryHistory
          history={history}
          opened={opened}
          onToggle={(id, open) => setOpened(open ? id : opened === id ? null : opened)}
          onMore={loadMore}
          onRetry={() => (history.items.length ? loadMore() : restartHistory())}
        />
      )}
    </SettingsPage>
  );
}

function InquiryHistory({
  history,
  opened,
  onToggle,
  onMore,
  onRetry,
}: {
  history: History;
  opened: string | null;
  onToggle: (inquiryId: string, open: boolean) => void;
  onMore: () => void;
  onRetry: () => void;
}) {
  if (!history.items.length) {
    if (history.error)
      return (
        <div className={settings.empty} role="alert">
          <p>{history.error}</p>
          <button type="button" className={s.retry} onClick={onRetry}>
            다시 불러오기
          </button>
        </div>
      );
    if (history.page < 0) return <p className={settings.empty}>문의 내역을 불러오고 있어요.</p>;
    return <p className={settings.empty}>아직 보낸 문의가 없어요.</p>;
  }
  return (
    <>
      <div className={settings.list}>
        {history.items.map((item) => (
          <details
            key={item.inquiryId}
            className={settings.notice}
            open={opened === item.inquiryId}
            onToggle={(event) => onToggle(item.inquiryId, event.currentTarget.open)}
          >
            <summary>
              <span>
                <span className={s.meta}>
                  {inquiryCategoryLabel(item.category)}
                  <em className={s[`status${item.status}`]}>{INQUIRY_STATUS_LABELS[item.status]}</em>
                </span>
                {item.title}
                <time dateTime={item.createdAt}>{formatInquiryTime(item.createdAt)}</time>
              </span>
              <Icon name="chevron" size={16} />
            </summary>
            <p>{item.content}</p>
            <InquiryAnswer item={item} />
          </details>
        ))}
      </div>
      {history.error && (
        <p className={s.error} role="alert">
          {history.error}{" "}
          <button type="button" className={s.retry} onClick={onRetry}>
            다시 불러오기
          </button>
        </p>
      )}
      {!history.error && history.page + 1 < history.totalPages && (
        <button type="button" className={s.more} disabled={history.loading} onClick={onMore}>
          {history.loading ? "불러오는 중…" : "더 보기"}
        </button>
      )}
    </>
  );
}

function InquiryAnswer({ item }: { item: MyInquiry }) {
  if (item.status === "CLOSED") return <div className={s.answer}>{CLOSED_INQUIRY_NOTICE}</div>;
  if (item.status !== "ANSWERED" || item.answer === null)
    return <div className={s.answer}>아직 답변을 기다리고 있어요. 답변이 오면 여기에서 볼 수 있어요.</div>;
  return (
    <div className={s.answer}>
      <strong>
        답변
        {item.answeredAt && <time dateTime={item.answeredAt}>{formatInquiryTime(item.answeredAt)}</time>}
      </strong>
      <p>{item.answer}</p>
    </div>
  );
}
