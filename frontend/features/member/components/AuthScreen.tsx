"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useId, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { startSocialLogin, takeSocialLoginError, takeSocialRestore, takeSocialRestoreDates } from "../oauth";
import type { Account } from "../types/account";
import { adminLoginDestination } from "../utils/adminLoginDestination";
import { restoreDatesOf, restoreDeadlineText, restoreFailure, restoreKeyOf, type RestoreDates } from "../utils/withdrawalRestore";
import { NEW_PASSWORD_RULE, validateCredentials, validateNickname } from "../utils/input";
import { resolveProtectedAccess } from "../utils/access";
import { SessionRecovery } from "./SessionRecovery";
import { ConsentChecklist } from "./ConsentChecklist";
import { consentPath, DEMO_CONSENT_POLICY, requiredAgreed, toSignUpConsent, type ConsentPolicy } from "../consent";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { Brand } from "@/components/Brand";

import { Icon } from "@/components/Icon";
import { SocialProviderLogo } from "./SocialProviderLogo";
import styles from "./AuthScreen.module.css";

// 브라우저에 공개되는 값이라 빌드할 때 번들에 들어간다(frontend/Dockerfile). 비어 있으면 그 버튼은 데모로 들어간다 (#339)
const SOCIAL_CLIENT_IDS = {
  kakao: process.env.NEXT_PUBLIC_KAKAO_CLIENT_ID ?? "",
  google: process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ?? "",
};

function destinationAfterAuthentication(account: Account, fallback: string) {
  const adminDestination = adminLoginDestination(account, fallback);
  if (!adminDestination) return fallback;
  return account.consentRequired ? consentPath(adminDestination) : adminDestination;
}

export function AuthScreen({
  signUp = false,
  returnTo = "/home",
}: {
  signUp?: boolean;
  returnTo?: string;
}) {
  const app = useApp();
  const router = useRouter();
  const search = useSearchParams();
  const [error, setError] = useState("");
  // 새 비밀번호 규칙 오류는 공통 오류 대신 비밀번호 칸 아래에 보인다 (#1056 리뷰)
  const [passwordError, setPasswordError] = useState("");
  // 소셜 콜백에서 실패하고 돌아왔을 때 띄우는 팝업과 그 문구 칸 (#440)
  const socialErrorDialog = useRef<HTMLDialogElement>(null);
  const socialErrorMessage = useRef<HTMLParagraphElement>(null);
  // 탈퇴 대기 계정의 복구 창(#701-S7). 이메일 로그인의 409와 소셜 콜백에서 넘어온 409가 같은 창을 연다. 열기 전에는 로그인 상태가 아니다
  const restoreDialog = useRef<HTMLDialogElement>(null);
  // 창을 연 로그인 시도의 복구 키. 복구 요청에 실어 이 시도의 계정만 복구한다(다른 탭이 복구 쿠키를 바꿔도) (#777 리뷰)
  const restoreKey = useRef<string | null>(null);
  const restoreDatesMessage = useRef<HTMLParagraphElement>(null);
  const restoreTitleId = useId();
  const [restoreBusy, setRestoreBusy] = useState(false);
  const [restoreError, setRestoreError] = useState("");
  const socialErrorTitleId = useId();
  const [busy, setBusy] = useState(false);
  const [email, setEmail] = useState("");
  const [verification] = useState(() => (search.get("preview") === "1" ? app.dependencies.emailVerificationPreview : app.dependencies.emailVerification).createSession())
  const [challenge, setChallenge] = useState<Awaited<ReturnType<typeof verification.send>> | null>(null);
  const [code, setCode] = useState("");
  const [verified, setVerified] = useState(false);
  const [verificationBusy, setVerificationBusy] = useState(false);
  const [verificationError, setVerificationError] = useState("");
  const [now, setNow] = useState(0);
  // 가입 화면의 동의 정책과 체크한 항목 (#506-S11)
  const [policy, setPolicy] = useState<ConsentPolicy | null>(null);
  const [policyError, setPolicyError] = useState("");
  const [agreed, setAgreed] = useState<ReadonlySet<string>>(new Set());
  const emailRef = useRef<HTMLInputElement>(null);
  const emailId = useId();
  const codeId = useId();
  const hintId = useId();
  const revision = useRef(0);
  const pendingVerification = useRef(false);
  useEffect(() => {
    if (!challenge) return;
    const timer = setInterval(() => {
      const timestamp = Date.now();
      setNow(timestamp);
      if (timestamp >= challenge.expiresAt && !verification.isVerified(email)) setVerified(false);
    }, 1000);
    return () => clearInterval(timer);
  }, [challenge, email, verification]);
  useEffect(() => () => { revision.current += 1; }, []);
  // 로그인 상태 확인이 끝나 폼과 팝업이 그려지면, 콜백 화면이 적어 둔 실패 문구를 꺼내 팝업으로 띄운다.
  // 꺼내면 지워져서 새로고침해도 다시 뜨지 않는다. 문구는 팝업에서만 쓰므로 상태에 두지 않는다 (#440)
  useEffect(() => {
    const dialog = socialErrorDialog.current;
    const paragraph = socialErrorMessage.current;
    if (!dialog || !paragraph || dialog.open) return;
    const message = takeSocialLoginError(window.sessionStorage);
    if (!message) return;
    paragraph.textContent = message;
    dialog.showModal();
  }, [app.sessionReady, app.account]);
  // 소셜 로그인 콜백이 탈퇴 대기 계정이라고 적어 두었으면 복구 창을 연다. 꺼내면 지워진다 (#701-S7)
  // 복구 마감을 굵게 보여 준다. 마감을 모르면 문단을 숨긴다 (12/9 QA)
  function showRestoreDeadline(dates: RestoreDates | null) {
    const message = restoreDatesMessage.current;
    if (!message) return;
    const until = restoreDeadlineText(dates);
    message.hidden = !until;
    const strong = message.querySelector("strong");
    if (strong) strong.textContent = until;
  }
  useEffect(() => {
    const dialog = restoreDialog.current;
    if (!dialog || dialog.open) return;
    const dates = takeSocialRestoreDates(window.sessionStorage);
    const key = takeSocialRestore(window.sessionStorage);
    if (!key) return;
    restoreKey.current = key;
    showRestoreDeadline(dates);
    dialog.showModal();
  }, [app.sessionReady, app.account]);
  const remaining = challenge ? Math.max(0, Math.ceil((challenge.expiresAt - now) / 1000)) : 0;
  const resendRemaining = challenge ? Math.max(0, Math.ceil((challenge.resendAt - now) / 1000)) : 0;

  const preview = search.get("preview") === "1";
  const emailVerified = verified;
  const previewQuery = preview ? "&preview=1" : "";
  // 화면 체험이거나 키가 없으면 지금처럼 탭 안의 데모 계정으로 들어간다
  const socialDemo = { kakao: preview || !SOCIAL_CLIENT_IDS.kakao, google: preview || !SOCIAL_CLIENT_IDS.google };
  const target = search.get("returnTo") ?? returnTo;
  const destination =
    target.startsWith("/") && !target.startsWith("//") && !target.includes("\\")
      ? target
      : "/home";
  // 동의 정책을 불러온다. 처음 들어올 때, 409로 약관이 바뀌었을 때, "다시 불러오기"를 눌렀을 때 같이 쓴다 (#506-S1·S4).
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
  // 가입 화면에 들어오면 동의 정책을 불러온다. 체험은 서버를 부르지 않고 같은 목록을 쓴다 (#506-S1·S11)
  useEffect(() => {
    if (!signUp || preview) return;
    let active = true;
    void loadPolicy(() => active);
    return () => { active = false; };
  }, [signUp, preview, loadPolicy]);
  // 화면에 보여 줄 정책. 체험이면 고정 목록이라 상태에 넣지 않고 그때 고른다
  const shownPolicy = preview ? DEMO_CONSENT_POLICY : policy;
  const consentReady = !signUp || (shownPolicy !== null && requiredAgreed(shownPolicy, agreed));
  // 이메일을 바꾸거나 [다시 인증]을 누르면 인증을 처음부터 한다. 진행 중이던 요청의 응답은 버린다
  function resetVerification() {
    revision.current += 1; verification.reset(); setChallenge(null); setCode(""); setVerified(false); setVerificationError(""); setError("");
  }
  async function sendCode() {
    if (pendingVerification.current || !emailRef.current?.reportValidity()) return;
    const current = revision.current;
    pendingVerification.current = true; setVerificationBusy(true); setVerificationError("");
    try {
      const next = await verification.send(email);
      if (current !== revision.current) return;
      setNow(Date.now()); setChallenge(next); setCode(""); setVerified(false); setError("");
    } catch (cause) { if (current === revision.current) setVerificationError(cause instanceof Error ? cause.message : "코드를 요청하지 못했어요."); }
    finally { pendingVerification.current = false; setVerificationBusy(false); }
  }
  async function verifyCode() {
    if (pendingVerification.current) return;
    const current = revision.current;
    pendingVerification.current = true; setVerificationBusy(true); setVerificationError("");
    try {
      await verification.verify(email, code);
      if (current !== revision.current) return;
      setVerified(true); setCode(""); setError("");
    } catch (cause) { if (current === revision.current) setVerificationError(cause instanceof Error ? cause.message : "인증 코드를 확인해 주세요."); }
    finally { pendingVerification.current = false; setVerificationBusy(false); }
  }
  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    // 실제 가입과 체험 모두 이메일 인증을 마쳐야 가입한다 (#279)
    if (signUp && !verification.isVerified(email)) {
      setError("이메일 인증을 먼저 완료해 주세요.");
      return;
    }
    if (!consentReady) {
      setError("필수 약관에 모두 동의해 주세요.");
      return;
    }
    setError("");
    setPasswordError("");
    setBusy(true);
    const data = new FormData(event.currentTarget);
    try {
      const input = {
        email: String(data.get("email")),
        password: String(data.get("password")),
      };
      if (preview) {
        validateCredentials(input);
        if (signUp) {
          validateNickname(String(data.get("nickname")));
          if (input.password !== String(data.get("confirmation"))) throw Error("비밀번호 확인이 일치하지 않아요.");
        }
        await app.authenticate(await app.dependencies.auth.startDemo({ fresh: true, nickname: signUp ? String(data.get("nickname")) : undefined }));
        router.push("/welcome");
        return;
      }
      const account = signUp
        ? await app.dependencies.auth.signUp({
            ...input,
            nickname: String(data.get("nickname")),
            confirmation: String(data.get("confirmation")),
            verificationToken: verification.token(email) ?? undefined,
            consent: shownPolicy ? toSignUpConsent(shownPolicy, agreed) : undefined,
          })
        : await app.dependencies.auth.signIn(input);
      await app.authenticate(account);
      // 새 일반 회원은 첫 선택에서 시작한다. 초대로 시작했다면 그 단계로 돌아간다 (#626-S2).
      router.push(destinationAfterAuthentication(account, signUp && destination === "/home" ? "/welcome" : destination));
    } catch (cause) {
      // 탈퇴를 신청한 계정이면 실패 문구 대신 복구를 묻는다. 서버가 409와 함께 복구 쿠키를 줬다 (#701-S7)
      const key = signUp ? null : restoreKeyOf(cause);
      if (key) {
        restoreKey.current = key;
        showRestoreDeadline(restoreDatesOf(cause));
        setRestoreError("");
        restoreDialog.current?.showModal();
        return;
      }
      // 그 사이 약관이 바뀌었으면 정책을 다시 불러와 처음부터 체크하게 한다 (#506-S4)
      if (signUp && cause instanceof ApplicationError && cause.code === "CONSENT_OUTDATED") {
        setAgreed(new Set());
        await loadPolicy();
      }
      const failure = cause instanceof Error ? cause.message : "로그인에 실패했어요.";
      if (failure === NEW_PASSWORD_RULE) setPasswordError(failure);
      else setError(failure);
    } finally {
      setBusy(false);
    }
  }
  // 복구하면 그 회원으로 로그인해 원래 가려던 곳으로 간다. 403이면 창을 닫고 다시 로그인하라고 알리고 로그인 상태로 두지 않는다 (#701-S7·S8)
  async function restore() {
    const key = restoreKey.current;
    if (!key) return;
    setRestoreBusy(true);
    setRestoreError("");
    try {
      const account = await app.dependencies.auth.restore(key);
      restoreDialog.current?.close();
      await app.authenticate(account);
      router.push(destinationAfterAuthentication(account, destination));
    } catch (cause) {
      const failure = restoreFailure(cause);
      if (failure.retry) setRestoreError(failure.message);
      else {
        restoreDialog.current?.close();
        setError(failure.message);
      }
    } finally {
      setRestoreBusy(false);
    }
  }
  const access = resolveProtectedAccess(app.sessionReady, app.account, app.sessionError);
  if (access === "loading") return <main id="main" className="route-loading" role="status">로그인 상태를 확인하고 있어요…</main>;
  if (access === "recovery-required") return <SessionRecovery />;
  return (
    <main id="main" className={styles.auth}>
      <div className={styles.brand}><Brand /></div>
      <section className={styles.formContent}>
        <header className={styles.heading}>
          <h1>{signUp ? "함께할 이야기를 시작해요" : "우리의 기억을 만나러 가요"}</h1>
          <p>{signUp ? "작은 일상부터 오래 간직할 추억까지." : "함께한 순간은 언제나 여기 있어요."}</p>
        </header>
        {preview && <p className={styles.previewNotice}>화면 체험 중이에요. 실제 계정을 만들거나 비밀번호를 저장하지 않아요.</p>}
        {!signUp && search.get("reset") === "1" && <p className={styles.previewNotice} role="status">비밀번호를 바꿨어요. 새 비밀번호로 로그인해 주세요.</p>}
        <form onSubmit={submit} className={styles.form}>
          <fieldset disabled={busy}>
            {signUp && <label>닉네임<input name="nickname" autoComplete="nickname" placeholder="기록에 남길 이름을 알려주세요" required maxLength={20} /></label>}
            <div className={styles.emailField}>
              <label htmlFor={emailId}>이메일</label>
              <div className={styles.emailRow}>
                <input id={emailId} ref={emailRef} name="email" type="email" autoComplete="email" inputMode="email" autoCapitalize="none" spellCheck={false} placeholder="이메일 주소를 입력해 주세요" required readOnly={signUp && emailVerified} value={email} onChange={(event) => {
                  setEmail(event.target.value); resetVerification();
                }} />
                {signUp && (emailVerified
                  ? <button type="button" className={styles.codeButton} disabled={busy} onClick={() => { resetVerification(); emailRef.current?.focus(); }}>다시 인증</button>
                  : <button type="button" className={styles.codeButton} disabled={!email.trim() || verificationBusy || resendRemaining > 0} onClick={() => void sendCode()}>{verificationBusy ? "확인 중…" : challenge ? resendRemaining > 0 ? `${resendRemaining}초 후 재전송` : "다시 받기" : "인증 코드 받기"}</button>)}
              </div>
              {signUp && challenge && !verified && <div className={styles.verificationField}>
                <label htmlFor={codeId}>인증 코드<span className={styles.codeTime} role="timer" aria-label="인증 코드 남은 시간">{Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")}</span></label>
                <div className={styles.emailRow}><input id={codeId} aria-label="인증 코드" aria-describedby={hintId} value={code} onChange={(event) => { setCode(event.target.value.replace(/\D/g, "").slice(0, 6)); setVerificationError(""); }} placeholder="6자리 숫자를 입력해 주세요" inputMode="numeric" autoComplete="one-time-code" maxLength={6} /><button type="button" className={styles.codeButton} disabled={code.length !== 6 || verificationBusy || remaining === 0} onClick={() => void verifyCode()}>확인</button></div>
                <p id={hintId} className={styles.emailHelp}>{"demoCode" in challenge ? <>체험용 코드 <strong>{challenge.demoCode}</strong> · 실제 메일은 발송되지 않아요.</> : "메일로 받은 6자리 숫자를 입력해 주세요. 메일이 보이지 않으면 스팸함도 확인해 주세요."}</p>
                {remaining === 0 && <p className={styles.emailError} role="status">인증 코드가 만료됐어요. 다시 받아 주세요.</p>}
              </div>}
              {signUp && emailVerified && <p className={styles.emailSuccess} role="status"><Icon name="check" size={15} />이메일 인증을 완료했어요.</p>}
              {signUp && verificationError && <p className={styles.emailError} role="alert">{verificationError}</p>}
            </div>
            <PasswordField name="password" label="비밀번호" signUp={signUp} error={passwordError} />
            {signUp && <PasswordField name="confirmation" label="비밀번호 확인" signUp />}
            {signUp && shownPolicy && <ConsentChecklist policy={shownPolicy} checked={agreed} onChange={setAgreed} />}
            {signUp && policyError && (
              <p className={styles.error} role="alert">
                {policyError}{" "}
                <button type="button" className="text-link" onClick={() => void loadPolicy()}>다시 불러오기</button>
              </p>
            )}
            {error && <p className={styles.error} role="alert">{error}</p>}
            <button className={styles.primary} type="submit" disabled={busy || verificationBusy || (signUp && !emailVerified) || !consentReady}>{busy ? "잠시만 기다려 주세요…" : signUp ? "가입하고 계속하기" : "로그인"}<Icon name="arrow" size={18} /></button>
          </fieldset>
        </form>
        {signUp ? (
          <p className={styles.switch}>이미 함께하고 있나요?<Link href={`/sign-in?returnTo=${encodeURIComponent(destination)}${previewQuery}`}>로그인</Link></p>
        ) : (
          // 비밀번호 찾기가 비밀번호 칸 아래에 작게 있어 잘 안 보였다. 회원가입과 한 줄에 둔다 (#620)
          // 실제 계정은 메일 인증으로 비밀번호를 찾고(#280), 체험은 이 탭의 데모 계정만 바꾼다
          <p className={styles.switch}>
            <Link href={preview ? "/reset-password?preview=1" : "/reset-password"}>{preview ? "데모 비밀번호 변경" : "비밀번호 찾기"}</Link>
            <span aria-hidden="true">|</span>
            <Link href={`/sign-up?returnTo=${encodeURIComponent(destination)}${previewQuery}`}>회원가입</Link>
          </p>
        )}
        <div className={styles.separator}><span>간편하게 시작하기</span></div>
        <div className={styles.socialButtons}>
          {([["kakao", "카카오"], ["google", "Google"]] as const).map(([key, label]) => <button key={key} className={key === "kakao" ? styles.kakao : styles.google} aria-label={`${label}로 계속하기`} type="button" disabled={busy} onClick={async () => {
            setError("");
            // state를 이 탭에 저장하고 제공자 동의 화면으로 간다. 돌아오면 콜백 화면(/auth/callback/{provider})이 이어서 한다
            if (!socialDemo[key]) {
              window.location.assign(startSocialLogin({ provider: key, clientId: SOCIAL_CLIENT_IDS[key], origin: window.location.origin, returnTo: destination, storage: window.sessionStorage }));
              return;
            }
            setBusy(true);
            try { await app.authenticate(await app.dependencies.auth.signInDemoProvider(key)); router.push(destination); }
            catch (cause) { setError(cause instanceof Error ? cause.message : "로그인하지 못했어요."); }
            finally { setBusy(false); }
          }}>
            <SocialProviderLogo provider={key} />
          </button>)}
        </div>
        {(socialDemo.kakao || socialDemo.google) && <p className={styles.socialNote}>소셜 로그인은 현재 데모로 동작해요.</p>}
        {/* 옛 소개 화면에 있던 고정 보리네 데모 진입점. 소개를 마친 기기도 다시 열 수 있게 로그인 화면에 둔다.
            옛 화면처럼 로그인한 계정이 없을 때만 보여 준다. 실제 계정 위에 데모 세션을 덮으면 로그아웃 뒤 서버 쿠키로 계정이 되살아난다. */}
        {!signUp && app.sessionReady && !app.account && <button className={styles.demoEntry} type="button" disabled={busy} onClick={async () => {
          if (app.account) { router.push("/home"); return; }
          setBusy(true); setError("");
          try { await app.startDemo(); router.push("/home"); }
          catch (cause) { setError(cause instanceof Error ? cause.message : "다시 시도해 주세요."); }
          finally { setBusy(false); }
        }}>보리네 기록 둘러보기<Icon name="chevron" size={15} /></button>}
      </section>
      {/* 복구 요청 중에는 Esc(cancel)로도 닫지 않는다. 닫혀도 응답이 오면 복구·로그인·이동이 이어지기 때문이다 (#777 리뷰) */}
      <dialog ref={restoreDialog} className="dialog" aria-labelledby={restoreTitleId} aria-busy={restoreBusy} onCancel={(event) => { if (restoreBusy) event.preventDefault(); }}>
        <h2 id={restoreTitleId}>탈퇴를 신청한 계정이에요. 복구할까요?</h2>
        <p ref={restoreDatesMessage} hidden><strong />까지 복구할 수 있어요.</p>
        {restoreError && <p role="alert">{restoreError}</p>}
        <div className="dialog-actions">
          <button type="button" className="button secondary" disabled={restoreBusy} onClick={() => restoreDialog.current?.close()}>닫기</button>
                    <button type="button" className="button primary" autoFocus disabled={restoreBusy} onClick={() => void restore()}>{restoreBusy ? "복구하는 중…" : "복구하기"}</button>
        </div>
      </dialog>
      <dialog ref={socialErrorDialog} className="dialog" aria-labelledby={socialErrorTitleId}>
        <h2 id={socialErrorTitleId}>소셜 로그인을 하지 못했어요</h2>
        <p ref={socialErrorMessage} />
        <div className="dialog-actions">
          <button type="button" className="button" autoFocus onClick={() => socialErrorDialog.current?.close()}>확인</button>
        </div>
      </dialog>
    </main>
  );
}

// error가 있으면 칸 바로 아래에 보이고, aria-describedby로 입력란과 연결한다 (#1056 리뷰)
export function PasswordField({ name, label, signUp = false, error = "" }: { name: string; label: string; signUp?: boolean; error?: string }) {
  const [visible, setVisible] = useState(false);
  const id = useId();
  const errorId = `${id}-error`;
  return <div className={styles.passwordField}><label htmlFor={id}>{label}</label><span className={styles.password}>
    <input id={id} name={name} type={visible ? "text" : "password"} autoComplete={signUp ? "new-password" : "current-password"} placeholder={name === "confirmation" ? "비밀번호를 한 번 더 입력해 주세요" : signUp ? "대문자·소문자·숫자·특수문자 포함 8자 이상" : "비밀번호를 입력해 주세요"} required minLength={8} maxLength={72} aria-invalid={error ? true : undefined} aria-describedby={error ? errorId : undefined} />
    {/* 글자 대신 눈 아이콘을 보여 주므로, 화면 읽기 프로그램은 aria-label로 "비밀번호 보기/숨기기"를 읽는다 (#438) */}
    <button type="button" aria-label={`${label} ${visible ? "숨기기" : "보기"}`} aria-pressed={visible} onClick={() => setVisible(!visible)}><Icon name={visible ? "eyeOff" : "eye"} size={20} /></button>
  </span>{error && <p id={errorId} className={styles.error} role="alert">{error}</p>}</div>;
}
