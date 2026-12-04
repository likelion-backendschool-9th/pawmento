"use client";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Brand } from "@/components/Brand";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { requiredAgreed, safeReturnTo, toSignUpConsent, consentPath, type ConsentPolicy } from "../consent";
import { resolveProtectedAccess } from "../utils/access";
import { AuthScreen } from "./AuthScreen";
import { ConsentChecklist } from "./ConsentChecklist";
import { SessionRecovery } from "./SessionRecovery";
import styles from "./AuthScreen.module.css";

// 지금 버전 약관에 동의하지 않은 회원이 거치는 동의 화면 (#506-S12)
// 소셜 첫 로그인 뒤, 보호 화면에 들어올 때, 어떤 API든 403 CONSENT_REQUIRED를 받았을 때 여기로 온다
export function ConsentScreen() {
  const app = useApp();
  const router = useRouter();
  const search = useSearchParams();
  const returnTo = safeReturnTo(search.get("returnTo"));
  const [policy, setPolicy] = useState<ConsentPolicy | null>(null);
  const [agreed, setAgreed] = useState<ReadonlySet<string>>(new Set());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [policyError, setPolicyError] = useState("");
  const [declined, setDeclined] = useState(false);

  // 동의 정책을 불러온다. 처음 들어올 때, 409로 약관이 바뀌었을 때, "다시 불러오기"를 눌렀을 때 같이 쓴다 (#506-S4·S12)
  // 상태는 응답 콜백 안에서만 바꾼다. 화면을 떠난 뒤 늦게 온 응답은 isActive로 버린다
  const loadPolicy = useCallback(
    (isActive: () => boolean = () => true) =>
      app.dependencies.member
        .consentPolicy()
        .then((loaded) => {
          if (isActive()) { setPolicy(loaded); setPolicyError(""); }
        })
        .catch(() => {
          if (isActive()) { setPolicy(null); setPolicyError("약관을 불러오지 못했어요. 다시 불러와 주세요."); }
        }),
    [app.dependencies.member],
  );

  useEffect(() => {
    let active = true;
    void loadPolicy(() => active);
    return () => { active = false; };
  }, [loadPolicy]);

  async function agree(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!policy || !requiredAgreed(policy, agreed)) return;
    setBusy(true);
    setError("");
    try {
      await app.dependencies.member.agreeConsent(toSignUpConsent(policy, agreed));
      // 계정의 consentRequired를 다시 읽어야 보호 화면이 다시 이 화면으로 보내지 않는다
      await app.retrySession();
      router.replace(returnTo);
    } catch (cause) {
      // 그 사이 약관이 바뀌었으면 정책을 다시 불러와 처음부터 체크하게 한다. 실패하면 "다시 불러오기"가 보인다 (#506-S4)
      if (cause instanceof ApplicationError && cause.code === "CONSENT_OUTDATED") {
        setAgreed(new Set());
        await loadPolicy();
      }
      setError(cause instanceof Error ? cause.message : "동의를 저장하지 못했어요.");
    } finally {
      setBusy(false);
    }
  }

  async function decline() {
    // 막 가입한 소셜 회원에게는 되돌릴 수 없는 탈퇴라, 요청 전에 결과를 먼저 알리고 확인받는다 (#506-S10)
    if (!window.confirm("약관에 동의하지 않으면 로그아웃해요. 방금 소셜로 가입한 계정이면 가입 정보도 지워지고 되돌릴 수 없어요. 계속할까요?")) return;
    setBusy(true);
    setError("");
    try {
      await app.dependencies.member.declineConsent();
      setDeclined(true);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "요청을 처리하지 못했어요.");
    } finally {
      setBusy(false);
    }
  }

  // 서버가 쿠키를 지웠으므로 세션을 다시 읽어 로그아웃 상태로 만든 뒤 로그인 화면으로 간다 (#506-S10)
  async function toSignIn() {
    await app.retrySession();
    router.replace("/sign-in");
  }

  const access = resolveProtectedAccess(app.sessionReady, app.account, app.sessionError);
  if (access === "loading") return <main id="main" className="route-loading" role="status">로그인 상태를 확인하고 있어요…</main>;
  if (access === "recovery-required") return <SessionRecovery />;
  if (access === "login-required" && !declined) return <AuthScreen returnTo={consentPath(returnTo)} />;

  return (
    <main id="main" className={styles.auth}>
      <div className={styles.brand}><Brand /></div>
      <section className={styles.formContent}>
        <header className={styles.heading}>
          <h1>약관에 동의해 주세요</h1>
          <p>서비스를 계속 이용하려면 필수 약관에 동의가 필요해요.</p>
        </header>
        {declined ? (
          <div className={styles.form}>
            <p className={styles.previewNotice} role="status">약관에 동의하지 않아 로그아웃했어요. 방금 소셜로 가입한 계정이면 가입 정보도 지웠어요.</p>
            <button className={styles.primary} type="button" onClick={() => void toSignIn()}>로그인 화면으로</button>
          </div>
        ) : (
          <form className={styles.form} onSubmit={(event) => void agree(event)}>
            <fieldset disabled={busy}>
              {policy && <ConsentChecklist policy={policy} checked={agreed} onChange={setAgreed} />}
              {policyError && (
                <p className={styles.error} role="alert">
                  {policyError}{" "}
                  <button type="button" className="text-link" onClick={() => void loadPolicy()}>다시 불러오기</button>
                </p>
              )}
              {error && <p className={styles.error} role="alert">{error}</p>}
              <button className={styles.primary} type="submit" disabled={busy || !policy || !requiredAgreed(policy, agreed)}>{busy ? "잠시만 기다려 주세요…" : "동의하고 시작하기"}</button>
              <button className={styles.demoEntry} type="button" onClick={() => void decline()}>동의하지 않음</button>
            </fieldset>
          </form>
        )}
      </section>
    </main>
  );
}
