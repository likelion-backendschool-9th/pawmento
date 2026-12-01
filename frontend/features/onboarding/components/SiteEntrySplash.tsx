"use client";
import { useEffect, useState, type ReactNode } from "react";
import { SPLASH_DURATION_MS } from "../content";
import { WelcomeSplash } from "./WelcomeSplash";

// 루트 레이아웃은 사이트 내부 이동 시 유지된다. 문서를 새로 열 때만 스플래시를 재생하며 완료 여부를 저장하지 않는다.
export function SiteEntrySplash({ children }: { children: ReactNode }) {
  const [finished, setFinished] = useState(false);
  useEffect(() => {
    // 제공자 동의 화면에서 돌아오는 소셜 로그인 콜백은 사이트에 새로 들어오는 것이 아니라 로그인의 중간 단계라 바로 넘긴다.
    // 주소는 브라우저에서 읽는다. 루트 레이아웃에서 usePathname을 쓰면 모든 화면의 미리 그리기가 막힌다 (#440)
    const callback = window.location.pathname.startsWith("/auth/callback/");
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const delay = callback ? 0 : reduced ? 150 : SPLASH_DURATION_MS;
    const timer = window.setTimeout(() => setFinished(true), delay);
    return () => window.clearTimeout(timer);
  }, []);
  return finished ? children : <WelcomeSplash />;
}
