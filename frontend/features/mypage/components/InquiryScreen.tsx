"use client";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import type { MyInquiry } from "@/features/inquiry/api/inquiryApi";
import {
  CLOSED_INQUIRY_NOTICE,
  formatInquiryTime,
  INQUIRY_CATEGORIES,
  INQUIRY_CONTENT_MAX,
  INQUIRY_STATUS_LABELS,
  INQUIRY_TITLE_MAX,
  inquiryCategoryLabel,
  inquiryDraftProblem,
  inquiryFailure,
  inquiryLength,
  type InquiryCategory,
} from "@/features/inquiry/utils/inquiryForm";
import { SettingsPage } from "./SettingsPages";
import settings from "./SettingsPages.module.css";
import s from "./InquiryScreen.module.css";

type Tab = "write" | "history";
type History = {
  items: MyInquiry[];
  page: number;
  totalPages: number;
  loading: boolean;
  error: string;
};

const EMPTY_HISTORY: History = { items: [], page: -1, totalPages: 0, loading: false, error: "" };

// 문의하기와 내 문의 내역 (#956-R1·R2). 서버 세션에서만 보내고 읽는다. 데모 계정은 서버에 회원이 없어 보내지 않는다
export function InquiryScreen() {
  const app = useApp();
  const router = useRouter();
  const server = app.sessionSource === "http";
  const api = app.dependencies.inquiries;
  const [tab, setTab] = useState<Tab>("write");
  const [category, setCategory] = useState<InquiryCategory>("SERVICE");
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState("");
  const [history, setHistory] = useState<History>(EMPTY_HISTORY);
  const [opened, setOpened] = useState<string | null>(null);
  // "더 보기"의 늦게 온 응답을 버리려고 조회마다 번호를 붙인다. 목록을 처음부터 다시 읽을 때도 번호를 올린다
  const request = useRef(0);

  const toLogin = useCallback(() => {
    const here = window.location.pathname + window.location.search;
    router.replace(`/sign-in?returnTo=${encodeURIComponent(here)}`);
  }, [router]);

  const showFailure = useCallback(
    (cause: unknown) => {
      const failure = inquiryFailure(cause, "문의 내역을 불러오지 못했어요.");
      if (failure.kind === "login-required") return toLogin();
      setHistory((previous) => ({ ...previous, loading: false, error: failure.message }));
    },
    [toLogin],
  );

  // 목록을 비우면(page -1) 첫 페이지를 다시 읽는다. 내역 탭을 처음 열 때, 보내기에 성공했을 때, 첫 페이지를 다시 시도할 때다.
  // 상태는 응답이 온 뒤에만 바꾼다. 읽는 동안 이 값이 바뀌지 않으므로 정리 함수가 진행 중인 요청을 끊지 않는다
  const needsFirstPage = server && tab === "history" && history.page < 0 && !history.error;
  useEffect(() => {
    if (!needsFirstPage) return;
    const controller = new AbortController();
    api.listMine(0, controller.signal).then(
      (result) => {
        if (controller.signal.aborted) return;
        setHistory({ items: result.items, page: result.page, totalPages: result.totalPages, loading: false, error: "" });
      },
      (cause) => {
        if (!controller.signal.aborted) showFailure(cause);
      },
    );
    return () => controller.abort();
  }, [needsFirstPage, api, showFailure]);

  function resetHistory() {
    request.current++;
    setHistory(EMPTY_HISTORY);
  }

  async function loadMore() {
    const current = ++request.current;
    const next = history.page + 1;
    setHistory((previous) => ({ ...previous, loading: true, error: "" }));
    try {
      const result = await api.listMine(next);
      if (current !== request.current) return;
      setHistory((previous) => ({
        items: [...previous.items, ...result.items],
        page: result.page,
        totalPages: result.totalPages,
        loading: false,
        error: "",
      }));
    } catch (cause) {
      if (current === request.current) showFailure(cause);
    }
  }

  const problem = inquiryDraftProblem({ category, title, content });

  async function submit() {
    if (!server || submitting) return;
    if (problem) {
      setFormError(problem);
      return;
    }
    setSubmitting(true);
    setFormError("");
    try {
      const created = await api.submit({ category, title, content });
      setTitle("");
      setContent("");
      setCategory("SERVICE");
      setOpened(created.inquiryId);
      setTab("history");
      resetHistory();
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
              onChange={(event) => setCategory(event.target.value as InquiryCategory)}
            >
              {INQUIRY_CATEGORIES.map(([value, label]) => (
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
          <label>
            문의 내용
            <textarea
              value={content}
              disabled={submitting}
              rows={6}
              onChange={(event) => setContent(event.target.value)}
              placeholder="어떤 도움이 필요하신가요?"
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
          onMore={() => void loadMore()}
          onRetry={() => (history.items.length ? void loadMore() : resetHistory())}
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
