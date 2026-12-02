"use client";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Brand } from "@/components/Brand";
import { callbackUri, consumeSocialLogin, destinationAfterSocialLogin, isSocialProvider } from "../oauth";
import styles from "./AuthScreen.module.css";

// 제공자 동의 화면에서 돌아오는 곳 (/auth/callback/{provider}, #339).
// 이 탭에서 시작한 요청인지 state로 확인한 뒤에만 code를 서버에 보낸다
export function SocialCallbackScreen() {
  const app = useApp();
  const router = useRouter();
  const params = useParams<{ provider: string }>();
  const search = useSearchParams();
  const [error, setError] = useState("");
  // 개발 모드에서는 effect가 두 번 돈다. code와 state는 한 번만 쓸 수 있어서, 두 번째 실행은 막는다
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return;
    started.current = true;
    finish().catch((cause) => setError(cause instanceof Error ? cause.message : "로그인하지 못했어요."));

    async function finish() {
      const provider = params.provider;
      if (!isSocialProvider(provider)) throw Error("지원하지 않는 로그인 방법이에요.");

      // 동의 화면에서 취소하면 code 없이 error만 온다. 저장한 state를 지우고 로그인 화면으로 돌아간다
      if (search.get("error")) {
        consumeSocialLogin({ provider, state: null, storage: window.sessionStorage });
        router.replace("/sign-in");
        return;
      }

      const state = search.get("state");
      const code = search.get("code");
      const request = consumeSocialLogin({ provider, state, storage: window.sessionStorage });
      if (!request || !state || !code) throw Error("로그인 요청을 확인하지 못했어요. 다시 로그인해 주세요.");

      const account = await app.dependencies.auth.signInSocial(provider, {
        code,
        state,
        redirectUri: callbackUri(window.location.origin, provider),
      });
      await app.authenticate(account);
      // replace라서 뒤로 가기로 콜백 화면에 돌아오지 않는다 (code를 다시 보내지 않는다)
      // 볼 수 있는 반려동물이 없으면 이메일 가입처럼 반려동물 등록 화면으로 보낸다 (#442)
      router.replace(await destinationAfterSocialLogin(() => app.dependencies.accessiblePets.list(), request.returnTo));
    }
  }, [app, params.provider, router, search]);

  return (
    <main id="main" className={styles.auth}>
      <div className={styles.brand}><Brand /></div>
      <section className={styles.formContent}>
        {error ? (
          <>
            <p className={styles.error} role="alert">{error}</p>
            <p className={styles.switch}><Link href="/sign-in">로그인 화면으로 돌아가기</Link></p>
          </>
        ) : (
          <p role="status">로그인하고 있어요…</p>
        )}
      </section>
    </main>
  );
}
