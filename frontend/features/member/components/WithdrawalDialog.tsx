"use client";
import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount, type Account } from "../types/account";
import { createWithdrawal } from "../utils/withdrawal";

// 실제 회원의 탈퇴 버튼과 창. 요청 전에 결과를 알리고 본인 확인을 받는다 (#701-S2~S6).
// 첫 시작 화면의 계정 줄과 내 정보가 같은 창을 쓰고, 내 정보는 아이를 넘기는 안내를 더한다(withPets).
// 창은 열 때만 body에 그린다. 계정 줄 안에 두면 줄의 글자 크기·정렬이 창 문구에 이어지기 때문이다
export function WithdrawalDialog({ triggerClassName, withPets = false }: { triggerClassName?: string; withPets?: boolean }) {
  const app = useApp();
  const [open, setOpen] = useState(false);
  const account = app.account;
  if (!account || isDemoAccount(account)) return null;
  return <>
    <button type="button" className={triggerClassName} onClick={() => setOpen(true)}>회원 탈퇴</button>
    {open && createPortal(<WithdrawalForm account={account} withPets={withPets} onClose={() => setOpen(false)} />, document.body)}
  </>;
}

function WithdrawalForm({ account, withPets, onClose }: { account: Account; withPets: boolean; onClose: () => void }) {
  const app = useApp();
  const router = useRouter();
  const dialog = useRef<HTMLDialogElement>(null);
  // 응답 전에 두 번 눌러도 요청은 하나만 보낸다 (#701-S5)
  const [withdraw] = useState(() => createWithdrawal({
    withdraw: (request) => app.dependencies.auth.withdraw(request),
    current: () => app.dependencies.auth.current(),
  }));
  const titleId = useId();
  const fieldId = useId();
  const [value, setValue] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  // 세션 확인이 실패한 뒤에는 다시 시도가 탈퇴 요청이 아니라 세션 확인부터 한다 (#701-S5)
  const [checkOnly, setCheckOnly] = useState(false);
  const byEmail = account.hasPassword === false;

  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal();
  }, []);

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const request = withdraw({ memberId: account.id, confirmation: byEmail ? { email: value.trim() } : { password: value }, checkOnly });
    setBusy(true);
    setError("");
    const step = await request;
    // 응답 전 두 번째 누름은 무시한다. 진행 표시는 첫 요청이 끝날 때 끈다
    if (!step) return;
    if (step.status === "withdrawn" || step.status === "unconfirmed") {
      dialog.current?.close();
      // 204·401이면 서버 쿠키가 이미 없어 화면의 로그인 상태만 비운다. 다른 회원의 쿠키면(다른 탭에서 계정을 바꿈) 그 로그인도 끝낸다
      if (step.status === "unconfirmed" && step.signOut) await app.signOut().catch(() => undefined);
      else app.invalidateSession();
      router.replace("/");
      if (step.status === "unconfirmed") app.notify(step.message);
      return;
    }
    if (step.status === "accountChanged") {
      // 탈퇴되지 않았다. 창을 닫고 지금 로그인한 계정을 다시 읽어 화면을 그 계정으로 맞춘다 (#155-S27)
      dialog.current?.close();
      app.notify(step.message);
      void app.retrySession();
      return;
    }
    setBusy(false);
    setCheckOnly(step.status === "checkFailed");
    setError(step.message);
  }

  return <dialog ref={dialog} className="dialog" aria-labelledby={titleId} aria-busy={busy} onClose={onClose} onCancel={(event) => { if (busy) event.preventDefault(); }}>
    <form onSubmit={(event) => void submit(event)}>
      <h2 id={titleId}>회원 탈퇴</h2>
      <p>탈퇴하면 바로 로그아웃되고, 계정은 30일 동안 보관돼요.</p>
      <p>30일 안에 다시 로그인하면 복구할 수 있어요.</p>
      <p>30일이 지나면 가족 반려동물에 남긴 기록과 커뮤니티 글까지 모두 지워져요. 지우고 싶지 않은 기록은 그 전에 복구해 주세요.</p>
      {withPets && <>
        <p>가족이 있는 아이는 가장 먼저 함께한 가족에게 넘어가요. 가족이 없는 아이는 30일 뒤 기록과 함께 지워져요.</p>
        <p>함께하던 다른 아이의 가족에서도 바로 빠져요. 계정을 복구해도 넘긴 아이의 소유권과 가족 관계는 돌아오지 않아요. 다시 함께하려면 초대를 받아야 해요.</p>
      </>}
      <label htmlFor={fieldId}>{byEmail ? "가입한 이메일" : "비밀번호"}</label>
      <input
        id={fieldId}
        name={byEmail ? "email" : "password"}
        type={byEmail ? "email" : "password"}
        autoComplete={byEmail ? "email" : "current-password"}
        {...(byEmail ? { inputMode: "email" as const, autoCapitalize: "none", spellCheck: false } : {})}
        required
        value={value}
        onChange={(event) => { setValue(event.target.value); setError(""); }}
      />
      {error && <p role="alert">{error}</p>}
      <div className="dialog-actions">
        <button type="button" className="button secondary" disabled={busy} onClick={() => dialog.current?.close()}>닫기</button>
        <button type="submit" className="button danger" disabled={busy}>{busy ? "확인하는 중…" : checkOnly ? "다시 시도" : "탈퇴하기"}</button>
      </div>
    </form>
  </dialog>;
}
