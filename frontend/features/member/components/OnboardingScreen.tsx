"use client";
import Link from "next/link";
import { redirect, RedirectType, useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Brand } from "@/components/Brand";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { PhotoPicker } from "@/components/PhotoPicker";
import { displayName, isDemoAccount } from "../types/account";
import { SessionRecovery } from "./SessionRecovery";
import { WithdrawalDialog } from "./WithdrawalDialog";
import type { Pet, PetInput } from "@/features/pet/types/Pet";
import { usePetKindInput } from "@/features/pet/hooks/usePetKindInput";
import type { PetKindDraft } from "@/features/pet/utils/petKindInput";
import { PetIntroductionFields, PetIntroductionHeading } from "@/features/pet/components/PetIntroductionFields";
import { today } from "@/lib/date";
import { isCalendarDate } from "@/lib/calendar";
import { useUnsavedChanges } from "@/features/shell/hooks/useUnsavedChanges";
import s from "./OnboardingScreen.module.css";

export type OnboardingStep = "choose" | "register" | "join";

export function OnboardingScreen({ step }: { step: OnboardingStep }) {
  const app = useApp();
  const router = useRouter();
  // 계정 줄에서 로그아웃을 눌렀는지. 실패해 다시 시도한 경우에도 끝나면 처음 화면으로 이어간다(#694 리뷰)
  const [signingOut, setSigningOut] = useState(false);
  const signedOut = app.sessionReady && !app.sessionError && !app.account;
  useEffect(() => {
    if (signingOut && signedOut) router.replace("/");
  }, [signingOut, signedOut, router]);
  if (!app.sessionReady || (signingOut && signedOut)) return <main className="route-loading" role="status">기록 공간을 준비하고 있어요…</main>;
  // 로그아웃이나 세션 확인이 실패하면 인증 화면과 같은 복구 화면에서 다시 시도한다
  if (app.sessionError) return <SessionRecovery />;
  // 함께할 아이가 없는 실제 회원도 같은 두 선택에서 시작한다. 카드는 실제 등록·초대 참여로 이어지고 체험 안내는 보이지 않는다(#626)
  if (app.account && !isDemoAccount(app.account)) {
    // 실제 계정의 등록·초대 단계는 일반 등록·참여 화면과 같은 기능을 쓴다(#626)
    if (step === "register") redirect("/pets/new", RedirectType.replace);
    if (step === "join") redirect("/family/join", RedirectType.replace);
    return <ServerStartChoices onSignOut={() => {
      setSigningOut(true);
      // 실패하면 sessionError가 남아 위의 복구 화면이 다시 시도를 보인다
      void app.signOut().catch(() => undefined);
    }} />;
  }
  if (!app.account || !isDemoAccount(app.account)) return <main className={s.screen}><Brand /><h1>첫 시작을 미리 만나보세요</h1><p>실제 계정과 구분되는 화면 체험이에요.</p><Link className={s.primary} href="/sign-in?preview=1">로그인 화면 체험하기</Link></main>;
  return <OnboardingBody key={`${app.account.id}:${step}`} step={step} />;
}

function ServerStartChoices({ onSignOut }: { onSignOut: () => void }) {
  const app = useApp();
  return <main id="main" className={s.screen} data-step="choose">
    <div className={s.brand}><Brand /></div>
    <section className={s.content}>
      <header className={s.heading}>
        <h1>어떻게 시작할까요?</h1>
        <p>처음 만드는 공간도, 함께 나누는 공간도 좋아요.</p>
      </header>
      <StartChoices registerHref="/pets/new" joinHref="/family/join" />
      {/* 함께하는 아이가 없어도 이 화면에서 로그아웃하거나 탈퇴할 수 있다(#626-S3, #701-S1) */}
      {app.account && <div className={s.accountRow}>
        <p>{displayName(app.account)} 계정으로 로그인했어요</p>
        <div className={s.accountActions}>
          <button type="button" onClick={onSignOut}>로그아웃</button>
          <span aria-hidden="true">·</span>
          <WithdrawalDialog />
        </div>
      </div>}
    </section>
  </main>;
}

function StartChoices({ registerHref, joinHref, children }: { registerHref: string; joinHref: string; children?: React.ReactNode }) {
  return <div className={s.choices}>
    <Link className={s.choice} href={registerHref}>
      <span className={s.profilePreview} aria-hidden="true"><Photo src="reference:portrait" alt="" /><span><Icon name="paw" size={14} /></span></span>
      <span><strong>처음 기록해요</strong><span className={s.choiceAction}>아이 소개하기 <Icon name="arrow" size={14} /></span></span>
    </Link>
    <Link className={`${s.choice} ${s.inviteChoice}`} href={joinHref}>
      <span className={s.invitationPreview} aria-hidden="true"><span className={s.invitationPhoto}><Photo src="reference:running" alt="" /></span><span className={s.invitationMail}><Icon name="mail" size={33} /><Icon name="paw" size={12} /></span></span>
      <span><strong>초대받았어요</strong><span className={s.choiceAction}>초대 코드로 함께하기 <Icon name="arrow" size={14} /></span></span>
    </Link>
    <p className={s.choiceNote}>어떤 방식으로 시작해도 괜찮아요.<br />나중에 다른 아이를 등록하거나 초대에 참여할 수 있어요.</p>
    {children}
  </div>;
}

function OnboardingBody({ step }: { step: OnboardingStep }) {
  const app = useApp();
  const router = useRouter();
  const [input, setInput] = useState<PetKindDraft<PetInput>>({ name: "", species: null, birthday: "", photoUrl: "" });
  const [birthdayUnknown, setBirthdayUnknown] = useState(false);
  const [code, setCode] = useState("");
  const [choosingMode, setChoosingMode] = useState(false);
  const [mode, setMode] = useState<Pet["mode"] | null>(null);
  const createdPetId = useRef<string | undefined>(undefined);
  const [busy, setBusy] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState("");
  const { field: kindField, pending: kindPending, confirmedInput } = usePetKindInput(input, setInput, () => { setSaved(false); setError(""); });
  const pending = useRef(false);
  const mounted = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const [memberPets] = useState(app.state.pets.length);
  const invitation = app.dependencies.onboardingPreview.invitation;
  useUnsavedChanges(!saved && step === "register" && Boolean(input.name || input.birthday || input.birthDatePreview || input.photoUrl || input.species !== null || kindPending || birthdayUnknown));

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (pending.current || !app.account || !isDemoAccount(app.account)) return;
    pending.current = true; setBusy(true); setError("");
    try {
      if (step === "register") {
        if (!confirmedInput) throw Error("동물 종류를 선택하거나 입력한 이름을 확정해 주세요.");
        if (input.birthday && input.birthday > today()) throw Error("생일은 오늘 또는 이전 날짜로 선택해 주세요.");
        if (!choosingMode) { setChoosingMode(true); return; }
        if (!mode) throw Error("시작할 공간을 선택해 주세요.");
        if (!createdPetId.current) {
          const pet = await app.dependencies.workspace.savePet(app.account.id, confirmedInput);
          createdPetId.current = pet.id;
        }
        await app.dependencies.workspace.changeMode(app.account.id, createdPetId.current, mode);
      } else await app.dependencies.onboardingPreview.join(app.account, code);
      if (!mounted.current) return;
      setSaved(true);
      await app.refresh();
      if (!mounted.current) return;
      router.replace("/home");
    } catch (cause) { if (mounted.current) setError(cause instanceof Error ? cause.message : "다시 시도해 주세요."); }
    finally { pending.current = false; if (mounted.current) setBusy(false); }
  }

  return <main id="main" className={s.screen} data-step={choosingMode ? "mode" : step}>
    <div className={s.brand}><Brand /></div>
    <section className={s.content}>
      {!choosingMode && step === "register" ? <PetIntroductionHeading /> : <header className={s.heading}>
        <h1>{choosingMode ? "어떤 공간에서 시작할까요?" : step === "choose" ? "어떻게 시작할까요?" : "함께할 초대가 도착했어요"}</h1>
        <p>{choosingMode ? "함께하는 오늘도, 오래 간직할 기억도 소중하니까요." : step === "choose" ? "처음 만드는 공간도, 함께 나누는 공간도 좋아요." : "초대한 분에게 받은 코드를 입력해 주세요."}</p>
      </header>}
      {step === "choose" ? <StartChoices registerHref="/welcome/register" joinHref="/welcome/join">
        {memberPets > 0 && <Link className={s.continue} href="/home">이미 함께하는 아이의 홈으로 →</Link>}
      </StartChoices> : <form onSubmit={submit} className={s.form}>
        <fieldset disabled={busy}>
          {choosingMode ? <>
            <div className={s.modeChoices} role="radiogroup" aria-label="시작할 공간">
              {([{ value: "ACTIVE", title: "일상", caption: "함께하는 오늘을 기록해요" }, { value: "GARDEN", title: "기억의 정원", caption: "그리운 아이의 추억을 간직해요" }] as const).map((option) => <label key={option.value} className={s.modeChoice} data-mode={option.value}>
                <input type="radio" name="mode" value={option.value} checked={mode === option.value} onChange={() => { setMode(option.value); setError(""); }} required />
                <span className={s.modeArt} aria-hidden="true" /><span className={s.modeCheck} aria-hidden="true">{mode === option.value && <Icon name="check" size={14} />}</span>
                <span><strong>{option.title}</strong><small>{option.caption}</small></span>
              </label>)}
            </div>
            <p className={s.modeNote}>선택한 공간은 나중에 반려동물 관리에서 바꿀 수 있어요.</p>
          </> : step === "register" ? <PetIntroductionFields
            name={input.name} onNameChange={(name) => setInput((old) => ({ ...old, name }))}
            kindField={kindField}
            birthday={input.birthDatePreview ?? input.birthday} onBirthdayChange={(selection) => { setSaved(false); const full = isCalendarDate(selection); setInput((old) => ({ ...old, birthday: full ? selection : "", birthDatePreview: full ? undefined : selection })); }}
            birthdayUnknown={birthdayUnknown} onBirthdayUnknownChange={(value) => { setSaved(false); setBirthdayUnknown(value); if (value) setInput((old) => ({ ...old, birthday: "", birthDatePreview: undefined })); }}
            photo={<PhotoPicker value={input.photoUrl} onChange={(photoUrl) => setInput((old) => ({ ...old, photoUrl }))} />}
          /> : <>
            <label>초대 코드<input className={s.code} value={code} onChange={(event) => { setCode(event.target.value.toUpperCase()); setError(""); }} placeholder="8자리 코드를 입력해 주세요" autoComplete="off" autoCapitalize="characters" spellCheck={false} maxLength={8} required /></label>
            <div className={s.demoCode}><span>체험용 코드</span><button type="button" onClick={() => { setCode(invitation.code); setError(""); }}>{invitation.code}<small>입력하기</small></button></div>
          </>}
          {error && <p className={s.error} role="alert">{error}</p>}
          <button className={s.primary} type="submit" disabled={busy || (choosingMode && !mode) || (step === "register" && !confirmedInput)}>{busy ? "기록 공간을 여는 중…" : step === "join" ? "함께 기록 시작하기" : choosingMode ? "이 공간에서 시작하기" : "다음"}<Icon name="arrow" size={18} /></button>
        </fieldset>
      </form>}
    </section>
    <p className={s.notice}>화면 체험이에요. 실제 계정이나 초대에 연결되지 않아요.</p>
  </main>;
}
