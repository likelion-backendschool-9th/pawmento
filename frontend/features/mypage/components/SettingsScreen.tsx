"use client";
import Link from "next/link";
import { useEffect, useState, useSyncExternalStore } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import {
  LifeHeading,
  lifeStyles as s,
} from "@/features/shell/components/LifeUi";
type InstallEvent = Event & {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: string }>;
};
const subscribe = (callback: () => void) => {
  window.addEventListener("online", callback);
  window.addEventListener("offline", callback);
  return () => {
    window.removeEventListener("online", callback);
    window.removeEventListener("offline", callback);
  };
};
export function SettingsScreen() {
  const app = useApp();
  const [install, setInstall] = useState<InstallEvent | null>(null);
  const offline = useSyncExternalStore(
    subscribe,
    () => !navigator.onLine,
    () => false,
  );
  useEffect(() => {
    const listener = (event: Event) => {
      event.preventDefault();
      setInstall(event as InstallEvent);
    };
    window.addEventListener("beforeinstallprompt", listener);
    if (process.env.NODE_ENV === "production" && "serviceWorker" in navigator)
      void navigator.serviceWorker
        .register("/service-worker.js")
        .catch(() => undefined);
    return () => window.removeEventListener("beforeinstallprompt", listener);
  }, []);
  return (
    <>
      <LifeHeading
        label="PREFERENCES"
        title="앱 설치 안내"
        body="PawMento를 홈 화면에서 편하게 열어보세요."
      />
      <div className="form-stack">
        <section className={s.panel}>
          <h2>앱처럼 사용하기</h2>
          <p>
            설치를 지원하는 브라우저에서는 PawMento를 홈 화면에 추가할 수
            있어요.
          </p>
          <button
            className="button primary"
            disabled={!install}
            onClick={async () => {
              if (!install) return;
              await install.prompt();
              const choice = await install.userChoice;
              app.notify(
                choice.outcome === "accepted"
                  ? "설치를 시작했어요."
                  : "설치를 취소했어요.",
              );
              setInstall(null);
            }}
          >
            <Icon name="download" size={16} />홈 화면에 설치
          </button>
          {!install && (
            <p className={s.meta}>
              버튼이 활성화되지 않으면 브라우저 메뉴의 ‘앱 설치’ 또는 ‘홈 화면에
              추가’를 확인해 주세요.
            </p>
          )}
          <div className={s.statusLine}>
            <span className={offline ? s.offlineDot : s.onlineDot} />
            {offline ? "현재 오프라인이에요." : "현재 온라인이에요."}
          </div>
          <Link className="text-link" href="/offline">
            오프라인 안내 보기
            <Icon name="arrow" size={15} />
          </Link>
        </section>
      </div>
    </>
  );
}
