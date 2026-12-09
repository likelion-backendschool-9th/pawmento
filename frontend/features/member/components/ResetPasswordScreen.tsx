"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { useApp } from "@/app/AppProvider";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import { lifeStyles as s } from "@/features/shell/components/LifeUi";
import { PasswordField } from "./AuthScreen";
import { NEW_PASSWORD_RULE } from "../utils/input";
import styles from "./AuthScreen.module.css";

const verificationHelp = [
  "가입된 이메일이면 인증번호를 보냈어요.",
  "메일이 보이지 않으면 스팸함도 확인해 주세요.",
  "소셜 로그인으로 가입했다면 비밀번호 없이 그 소셜 계정으로 로그인해 주세요.",
];

export function ResetPasswordScreen() {
  const search = useSearchParams();
  return search.get("preview") === "1" ? <DemoPasswordReset /> : <PasswordReset />;
}

function message(cause: unknown, fallback: string) {
  return cause instanceof Error ? cause.message : fallback;
}

// 메일 인증 → 새 비밀번호 (#280-S16).
// 서버는 가입 여부와 상관없이 같은 202를 주므로, 화면도 "가입된 이메일이면"이라고만 안내한다 (#280 Q3)
function PasswordReset() {
  const app = useApp();
  // 로그인 상태를 확인하는 동안 폼을 열면, 로그인한 사람이 다른 이메일로 인증번호를 받을 수 있다 (#618-S1, #635 리뷰)
  if (!app.sessionReady) {
    return <main className="route-loading" role="status">로그인 상태를 확인하고 있어요…</main>;
  }
  // 로그인한 상태로 들어오면 비밀번호 찾기가 아니라 변경이다. 내 계정 이메일로만 바꾼다. 데모 세션은 서버 계정이 아니다 (#618)
  const signedInEmail = app.sessionSource === "http" ? app.account?.email ?? null : null;
  // 계정 이메일이 바뀌면 key가 바뀌어 폼을 새로 만든다. 이전 이메일의 인증번호·타이머·인증 세션이 남지 않는다
  return (
    <main id="main" className={styles.auth}>
      <div className={styles.brand}><Brand /></div>
      <section className={styles.formContent}>
        <header className={styles.heading}>
          <h1>{signedInEmail ? "비밀번호 변경" : "비밀번호를 잊으셨나요?"}</h1>
          <p>{signedInEmail ? "내 계정 이메일로 인증번호를 보내 드려요." : "가입한 이메일로 인증번호를 보내 드려요."}</p>
        </header>
        <PasswordResetForm
          key={signedInEmail ?? ""}
          signedInEmail={signedInEmail}
          completionAction={<Link className={styles.primary} href="/account">계정 설정으로</Link>}
        />
        {/* 로그인한 상태에서는 로그인으로 가는 안내를 보이지 않는다 (#618) */}
        {!signedInEmail && <p className={styles.switch}>비밀번호가 기억났나요?<Link href="/sign-in">로그인</Link></p>}
      </section>
    </main>
  );
}

export function PasswordResetForm({ signedInEmail, className, completionAction }: {
  signedInEmail: string | null;
  className?: string;
  completionAction?: ReactNode;
}) {
  const app = useApp();
  const router = useRouter();
  const [verification] = useState(() => app.dependencies.passwordResetVerification.createSession());
  const [typedEmail, setTypedEmail] = useState("");
  const email = signedInEmail ?? typedEmail;
  const [done, setDone] = useState(false);
  const [challenge, setChallenge] = useState<Awaited<ReturnType<typeof verification.send>> | null>(null);
  const [code, setCode] = useState("");
  const [verified, setVerified] = useState(false);
  const [now, setNow] = useState(0);
  const [busy, setBusy] = useState(false);
  const [verificationError, setVerificationError] = useState("");
  const [error, setError] = useState("");
  // 새 비밀번호 규칙 오류는 공통 오류 대신 새 비밀번호 칸 아래에 보인다 (#1056 리뷰)
  const [passwordError, setPasswordError] = useState("");
  const [matches, setMatches] = useState(false);
  const emailRef = useRef<HTMLInputElement>(null);
  // 버튼을 빠르게 두 번 눌러도 요청은 하나만 보낸다. state는 다음 렌더에야 바뀌어서 ref로 막는다
  const pending = useRef(false);
  // 이메일을 바꾸면 1 늘린다. 그 전에 보낸 요청의 응답은 버린다
  const revision = useRef(0);
  const emailId = useId();
  const codeId = useId();

  useEffect(() => {
    if (!challenge) return;
    const timer = setInterval(() => {
      setNow(Date.now());
      // 인증 토큰(30분)이 만료되면 인증 전으로 되돌린다. 완료 안내를 띄운 채 저장에서 거절되지 않게 한다 (#280-S16, 리뷰)
      // resetVerification()은 렌더마다 새로 만들어져 의존성에 넣을 수 없어, 같은 초기화를 여기에 직접 쓴다
      if (verified && !verification.isVerified(email)) {
        revision.current += 1; verification.reset();
        setChallenge(null); setCode(""); setVerified(false); setError("");
        setVerificationError("인증 시간이 지났어요. 인증번호를 다시 받아 주세요.");
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [challenge, verified, email, verification]);
  useEffect(() => () => { revision.current += 1; }, []);
  const remaining = challenge ? Math.max(0, Math.ceil((challenge.expiresAt - now) / 1000)) : 0;
  const resendRemaining = challenge ? Math.max(0, Math.ceil((challenge.resendAt - now) / 1000)) : 0;

  function resetVerification() {
    revision.current += 1; verification.reset();
    setChallenge(null); setCode(""); setVerified(false); setVerificationError(""); setError("");
  }

  // 요청 하나를 보내는 공통 틀: 겹치지 않게 막고, 이메일이 바뀐 뒤 온 응답은 버린다
  async function run(action: () => Promise<void>, fallback: string) {
    if (pending.current) return;
    const current = revision.current;
    pending.current = true; setBusy(true); setVerificationError("");
    try { await action(); }
    catch (cause) { if (current === revision.current) setVerificationError(message(cause, fallback)); }
    finally { pending.current = false; setBusy(false); }
  }

  function sendCode() {
    if (!emailRef.current?.reportValidity()) return;
    const current = revision.current;
    void run(async () => {
      const next = await verification.send(email);
      if (current !== revision.current) return;
      setNow(Date.now()); setChallenge(next); setCode("");
    }, "인증번호를 요청하지 못했어요.");
  }

  function verifyCode() {
    const current = revision.current;
    void run(async () => {
      await verification.verify(email, code);
      if (current !== revision.current) return;
      setVerified(true); setCode("");
    }, "인증번호를 확인해 주세요.");
  }

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending.current) return;
    const data = new FormData(event.currentTarget);
    pending.current = true; setBusy(true); setError(""); setPasswordError("");
    try {
      await app.dependencies.auth.resetPassword({
        email,
        password: String(data.get("password")),
        confirmation: String(data.get("confirmation")),
        // 확인한 이메일과 다르거나 토큰이 만료됐으면 null이고, 세션이 "이메일 인증을 먼저 완료해 주세요."를 던진다
        verificationToken: verification.token(email),
      });
      // 로그인한 상태면 이 화면에서 끝났다고 알린다. 지금 로그인은 그대로다 (#618)
      if (signedInEmail) {
        setDone(true);
        return;
      }
      // 바꾼 뒤 로그인 상태로 만들지 않는다. 로그인 화면에서 새 비밀번호로 들어온다 (#280)
      router.replace("/sign-in?reset=1");
    } catch (cause) {
      const failure = message(cause, "비밀번호를 바꾸지 못했어요.");
      if (failure === NEW_PASSWORD_RULE) setPasswordError(failure);
      else setError(failure);
    } finally {
      pending.current = false; setBusy(false);
    }
  }

  const formClassName = className ? `${styles.form} ${className}` : styles.form;
  if (done) {
    return (
      <div className={formClassName}>
        <p className={styles.previewNotice} role="status">비밀번호를 바꿨어요. 다음 로그인부터 새 비밀번호를 써 주세요.</p>
        {completionAction}
      </div>
    );
  }

  return (
    <form
      onSubmit={submit}
      className={formClassName}
      onChange={(event) => {
        const data = new FormData(event.currentTarget);
        setMatches(Boolean(data.get("password")) && data.get("password") === data.get("confirmation"));
      }}
    >
      <fieldset disabled={busy}>
        <div className={styles.emailField}>
          <label htmlFor={emailId}>이메일</label>
          <div className={styles.emailRow}>
            <input id={emailId} ref={emailRef} name="email" type="email" autoComplete="email" inputMode="email" autoCapitalize="none" spellCheck={false} placeholder="가입한 이메일 주소를 입력해 주세요" required readOnly={verified || signedInEmail !== null} value={email} onChange={(event) => { setTypedEmail(event.target.value); resetVerification(); }} />
            {verified
              ? <button type="button" className={styles.codeButton} onClick={() => { resetVerification(); emailRef.current?.focus(); }}>다시 인증</button>
              : <button type="button" className={styles.codeButton} disabled={!email.trim() || resendRemaining > 0} onClick={sendCode}>{challenge ? resendRemaining > 0 ? `${resendRemaining}초 후 재전송` : "다시 받기" : "인증번호 받기"}</button>}
          </div>
          {challenge && !verified && <div className={styles.verificationField}>
            <label htmlFor={codeId}>인증번호<span className={styles.codeTime} role="timer" aria-label="인증번호 남은 시간">{Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")}</span></label>
            <div className={styles.emailRow}>
              <input id={codeId} value={code} onChange={(event) => { setCode(event.target.value.replace(/\D/g, "").slice(0, 6)); setVerificationError(""); }} placeholder="6자리 숫자를 입력해 주세요" inputMode="numeric" autoComplete="one-time-code" maxLength={6} />
              <button type="button" className={styles.codeButton} disabled={code.length !== 6 || remaining === 0} onClick={verifyCode}>확인</button>
            </div>
            <p className={styles.emailHelp}>
              {verificationHelp.map((sentence) => <span key={sentence}>{sentence}{" "}</span>)}
            </p>
            {remaining === 0 && <p className={styles.emailError} role="status">인증번호가 만료됐어요. 다시 받아 주세요.</p>}
          </div>}
          {verified && <p className={styles.emailSuccess} role="status"><Icon name="check" size={15} />이메일 인증을 완료했어요.</p>}
          {verificationError && <p className={styles.emailError} role="alert">{verificationError}</p>}
        </div>
        {verified && <>
          <PasswordField name="password" label="새 비밀번호" signUp error={passwordError} />
          <PasswordField name="confirmation" label="새 비밀번호 확인" signUp />
        </>}
        {error && <p className={styles.error} role="alert">{error}</p>}
        {/* 두 비밀번호가 같아야 눌린다 (#280-S16) */}
        <button className={styles.primary} type="submit" disabled={busy || !verified || !matches}>{busy ? "잠시만 기다려 주세요…" : "비밀번호 바꾸기"}<Icon name="arrow" size={18} /></button>
      </fieldset>
    </form>
  );
}

// 체험 화면 전용. 이 탭에서 가입한 데모 계정만 바꾸고 메일은 보내지 않는다
function DemoPasswordReset() {
  return (
    <div className={s.standalone}>
      <h1>데모 비밀번호 변경</h1>
      <p>현재 탭에서 가입한 데모 계정만 변경할 수 있어요. 실제 이메일이나 인증 코드는 발송하지 않습니다.</p>
      <DemoPasswordResetForm
        completionAction={<Link href="/sign-in?preview=1" className="button primary">로그인으로</Link>}
        formFooter={<Link href="/sign-in?preview=1" className="text-link">로그인으로 돌아가기</Link>}
      />
    </div>
  );
}

export function DemoPasswordResetForm({ accountEmail, className, completionAction, formFooter }: {
  accountEmail?: string;
  className?: string;
  completionAction?: ReactNode;
  formFooter?: ReactNode;
}) {
  const app = useApp();
  const [error, setError] = useState("");
  const [done, setDone] = useState(false);
  const formClassName = className ? `form-stack ${className}` : "form-stack";
  return (
    <>
      {done ? (
        <>
          <p role="status">이 탭의 데모 비밀번호를 변경했어요.</p>
          {completionAction}
          <button className="text-link" onClick={() => setDone(false)}>다시 변경하기</button>
        </>
      ) : (
        <form
          className={formClassName}
          onSubmit={async (event) => {
            event.preventDefault();
            setError("");
            const data = new FormData(event.currentTarget);
            try {
              if (data.get("password") !== data.get("confirmation")) throw Error("비밀번호 확인이 일치하지 않아요.");
              await app.dependencies.auth.resetDemoPassword({
                email: accountEmail ?? String(data.get("email")),
                password: String(data.get("password")),
              });
              setDone(true);
            } catch (cause) {
              setError(message(cause, "변경하지 못했어요."));
            }
          }}
        >
          <label>이메일<input name="email" type="email" defaultValue={accountEmail} readOnly={accountEmail !== undefined} required /></label>
          <label>새 데모 비밀번호<input name="password" type="password" required minLength={8} maxLength={72} /></label>
          <label>비밀번호 확인<input name="confirmation" type="password" required minLength={8} /></label>
          {error && <p className="error" role="alert">{error}</p>}
          <button className="button primary">데모 비밀번호 변경</button>
          {formFooter}
        </form>
      )}
    </>
  );
}
