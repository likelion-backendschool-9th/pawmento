"use client";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef } from "react";
import { useApp } from "@/app/AppProvider";
import { Brand } from "@/components/Brand";
import { callbackUri, consumeSocialLink, consumeSocialLogin, destinationAfterSocialLogin, isSocialProvider, rememberSocialLinkResult, rememberSocialLoginError, rememberSocialRestore, type SocialProvider } from "../oauth";
import { restoreDatesOf, restoreKeyOf } from "../utils/withdrawalRestore";
import { consentPath } from "../consent";
import { adminLoginDestination } from "../utils/adminLoginDestination";
import styles from "./AuthScreen.module.css";

const PROVIDER_NAMES: Record<SocialProvider, string> = { kakao: "카카오", google: "구글" };
const LINK_RETRY = "연결하지 못했어요. 다시 연결해 주세요.";
// 제공자 동의 화면에서 돌아오는 곳 (/auth/callback/{provider}, #339).
// 이 탭에서 시작한 요청인지 state로 확인한 뒤에만 code를 서버에 보낸다
export function SocialCallbackScreen() {
  const app = useApp();
  const router = useRouter();
  const params = useParams<{ provider: string }>();
  const search = useSearchParams();
  // 개발 모드에서는 effect가 두 번 돈다. code와 state는 한 번만 쓸 수 있어서, 두 번째 실행은 막는다
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return;
    started.current = true;
    // state 확인을 통과하면 원래 가려던 곳을 알게 된다. 실패하고 돌아갈 때 로그인 화면에 넘겨,
    // 이어서 다른 방법으로 로그인해도 그곳으로 가게 한다 (#441 리뷰)
    let returnTo: string | null = null;
    finish().catch((cause) => {
      // 실패 문구는 로그인 화면이 팝업으로 보여 준다. 콜백 화면에 머물지 않는다 (#440)
      // 탈퇴 대기 계정(409 WITHDRAWAL_PENDING)이면 실패가 아니라 로그인 화면이 복구를 묻는다 (#701-S7)
      const restoreKey = restoreKeyOf(cause);
      if (restoreKey) rememberSocialRestore(window.sessionStorage, restoreKey, restoreDatesOf(cause));
      else rememberSocialLoginError(window.sessionStorage, cause instanceof Error ? cause.message : "로그인하지 못했어요.");
      router.replace(returnTo ? `/sign-in?returnTo=${encodeURIComponent(returnTo)}` : "/sign-in");
    });

    async function finish() {
      const provider = params.provider;
      if (!isSocialProvider(provider)) throw Error("지원하지 않는 로그인 방법이에요.");

      // 제공자가 code 대신 error를 돌려주면 저장한 state를 지운다.
      // 동의 화면에서 취소한 것(access_denied)이면 조용히 로그인 화면으로 돌아가고,
      // 제공자 장애 같은 그 밖의 오류는 팝업으로 알린다 (#441 리뷰)
      const providerError = search.get("error");
      if (providerError) {
        // 연결 중이었으면 로그인 화면이 아니라 내 계정 설정으로 돌아간다. 취소(access_denied)는 문구 없이 돌아간다 (#927)
        if (consumeSocialLink({ provider, state: null, storage: window.sessionStorage })) {
          if (providerError !== "access_denied") rememberSocialLinkResult(window.sessionStorage, LINK_RETRY);
          router.replace("/account");
          return;
        }
        consumeSocialLogin({ provider, state: null, storage: window.sessionStorage });
        if (providerError === "access_denied") {
          router.replace("/sign-in");
          return;
        }
        throw Error("로그인 중 문제가 생겼어요. 잠시 뒤 다시 시도해 주세요.");
      }

      const state = search.get("state");
      const code = search.get("code");
      const link = consumeSocialLink({ provider, state, storage: window.sessionStorage });
      if (link) {
        await finishLink(provider, link === "link" ? state : null, code);
        return;
      }
      const request = consumeSocialLogin({ provider, state, storage: window.sessionStorage });
      if (!request || !state || !code) throw Error("로그인 요청을 확인하지 못했어요. 다시 로그인해 주세요.");
      returnTo = request.returnTo;

      const account = await app.dependencies.auth.signInSocial(provider, {
        code,
        state,
        redirectUri: callbackUri(window.location.origin, provider),
      });
      await app.authenticate(account);
      // 막기가 켜진 뒤 처음 소셜로 들어왔거나 약관이 바뀌었으면 동의 화면을 먼저 거친다 (#506-S12)
      if (account.consentRequired) {
        router.replace(consentPath(adminLoginDestination(account, request.returnTo) ?? request.returnTo));
        return;
      }
      // replace라서 뒤로 가기로 콜백 화면에 돌아오지 않는다 (code를 다시 보내지 않는다)
      // 볼 수 있는 반려동물이 없으면 이메일 가입처럼 반려동물 등록 화면으로 보낸다 (#442)
      router.replace(await destinationAfterSocialLogin(() => app.dependencies.accessiblePets.list(), request.returnTo, account));
    }

    // 연결 콜백. 결과 문구를 남기고 내 계정 설정으로 돌아간다. 실패해도 로그인 화면으로 보내지 않는다 (#927, #109-S10·S17·S20)
    async function finishLink(provider: SocialProvider, state: string | null, code: string | null) {
      try {
        if (!state || !code) throw Error(LINK_RETRY);
        await app.dependencies.member.linkSocial(provider, { code, state, redirectUri: callbackUri(window.location.origin, provider) });
        rememberSocialLinkResult(window.sessionStorage, `${PROVIDER_NAMES[provider]} 계정을 연결했어요.`);
      } catch (cause) {
        rememberSocialLinkResult(window.sessionStorage, cause instanceof Error ? cause.message : LINK_RETRY);
      }
      router.replace("/account");
    }
  }, [app, params.provider, router, search]);

  return (
    <main id="main" className={styles.auth}>
      <div className={styles.brand}><Brand /></div>
      <section className={styles.formContent}>
        <p role="status">로그인하고 있어요…</p>
      </section>
    </main>
  );
}
