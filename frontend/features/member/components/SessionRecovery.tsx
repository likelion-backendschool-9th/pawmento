"use client";
import { useApp } from "@/app/AppProvider";

export function SessionRecovery() {
  const { retrySession } = useApp();
  return (
    <main className="route-loading">
      <section role="alert">
        <h1>로그인 상태를 확인하지 못했어요</h1>
        <p>연결을 확인하고 다시 시도해 주세요.</p>
        <button type="button" className="button primary" onClick={() => void retrySession()}>
          다시 시도
        </button>
      </section>
    </main>
  );
}
