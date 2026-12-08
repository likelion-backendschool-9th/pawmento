"use client";
import { useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import s from "@/features/mypage/components/SettingsPages.module.css";
import type { SocialAccounts } from "../api/memberApi";
import { startSocialLink, takeSocialLinkResult, type SocialProvider } from "../oauth";
import logo from "./SocialAccountsSection.module.css";
import { SocialProviderLogo } from "./SocialProviderLogo";

const PROVIDERS: { provider: SocialProvider; name: string; clientId: string }[] = [
  { provider: "kakao", name: "카카오", clientId: process.env.NEXT_PUBLIC_KAKAO_CLIENT_ID ?? "" },
  { provider: "google", name: "구글", clientId: process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ?? "" },
];

// 내 계정 설정의 로그인 방법. 소셜 계정을 연결하고 해제한다. 마지막 로그인 방법은 해제할 수 없다 (#927, #109-R3~R5)
export function SocialAccountsSection() {
  const app = useApp();
  const member = app.dependencies.member;
  const [accounts, setAccounts] = useState<SocialAccounts | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  // 연결 콜백이 남긴 결과 문구. 한 번 꺼내면 지워지므로 ref에 두어 개발 모드의 두 번 실행에도 잃지 않는다
  const linkResult = useRef<string | null>(null);

  useEffect(() => {
    let active = true;
    linkResult.current ??= takeSocialLinkResult(window.sessionStorage);
    member.socialAccounts().then(
      (next) => {
        if (!active) return;
        setAccounts(next);
        if (linkResult.current) setMessage(linkResult.current);
      },
      (cause: unknown) => {
        if (active) setMessage(cause instanceof Error ? cause.message : "로그인 방법을 불러오지 못했어요.");
      },
    );
    return () => { active = false; };
  }, [member]);

  // 서버에서 state를 받아 제공자 로그인으로 간다. 돌아오면 콜백 화면이 연결을 끝낸다
  async function link(provider: SocialProvider, clientId: string) {
    setBusy(true);
    setMessage("");
    try {
      const state = await member.startSocialLink(provider);
      window.location.assign(startSocialLink({ provider, clientId, origin: window.location.origin, state, storage: window.sessionStorage }));
    } catch (cause) {
      setMessage(cause instanceof Error ? cause.message : "연결을 시작하지 못했어요.");
      setBusy(false);
    }
  }

  async function unlink(provider: SocialProvider, name: string) {
    setBusy(true);
    setMessage("");
    try {
      await member.unlinkSocial(provider);
      setAccounts(await member.socialAccounts());
      setMessage(`${name} 계정 연결을 해제했어요.`);
    } catch (cause) {
      setMessage(cause instanceof Error ? cause.message : "연결을 해제하지 못했어요.");
    } finally {
      setBusy(false);
    }
  }

  if (!accounts) return message ? <p role="status">{message}</p> : null;
  // 비밀번호와 연결된 소셜 계정을 합친 로그인 방법 수. 하나뿐이면 해제할 수 없다 (#109-S13)
  const methods = (accounts.hasPassword ? 1 : 0) + accounts.linked.length;
  return (
    <>
      {PROVIDERS.map(({ provider, name, clientId }) => {
        const linked = accounts.linked.includes(provider);
        return (
          <div key={provider} className={s.row}>
          <span className={`${logo.logo} ${logo[provider]}`}><SocialProviderLogo provider={provider} /></span>
            <div className={s.rowCopy}>
              <strong>{name}</strong>
              <small>{linked ? (methods <= 1 ? "연결됨 · 마지막 로그인 방법이라 해제할 수 없어요" : "연결됨") : "연결 안 됨"}</small>
            </div>
            {linked
              ? <button type="button" className="button secondary" disabled={busy || methods <= 1} onClick={() => void unlink(provider, name)}>연결 해제</button>
              : <button type="button" className="button secondary" disabled={busy || !clientId} onClick={() => void link(provider, clientId)}>연결하기</button>}
          </div>
        );
      })}
      {message && <p role="status">{message}</p>}
    </>
  );
}
