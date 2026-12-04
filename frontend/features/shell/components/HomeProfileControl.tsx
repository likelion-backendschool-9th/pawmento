"use client";
import { useEffect, useId, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { Icon } from "@/components/Icon";
import { useConfirmNavigation } from "@/components/UnsavedChangesProvider";
import { useOptionalSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { NavPetPortrait, type NavigationPet } from "./NavPetPortrait";
import shell from "./SpaceShell.module.css";
import s from "./HomeProfileControl.module.css";

type Choice = NavigationPet & { name: string };
export function HomeProfileControl({ pet, active }: { pet?: NavigationPet; active: boolean }) {
  const app = useApp(), selection = useOptionalSelectedPetContext(), router = useRouter();
  const confirmNavigation = useConfirmNavigation();
  const opener = useRef<HTMLButtonElement>(null), dialog = useRef<HTMLDialogElement>(null);
  const track = useRef<HTMLDivElement>(null), timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const press = useRef<{ x: number; y: number } | null>(null), suppressClick = useRef(false);
  const request = useRef(0), mounted = useRef(false);
  const title = useId(), hint = `${title}-hint`;
  const [open, setOpen] = useState(false), [loading, setLoading] = useState(false);
  const [choices, setChoices] = useState<Choice[]>([]), [candidate, setCandidate] = useState<Choice | null>(null);
  const [error, setError] = useState(""), [busy, setBusy] = useState(false), [page, setPage] = useState(0);
  const others = choices.filter(item => item.id !== pet?.id);
  const pages = Math.ceil(others.length / 6);
  function stopPress() { if (timer.current) clearTimeout(timer.current); timer.current = null; press.current = null; }
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; if (timer.current) clearTimeout(timer.current); };
  }, []);
  const currentSession = () => app.sessionSource !== "http" || Boolean(app.account && app.isHttpSessionCurrent(app.account.id, app.sessionGeneration));
  async function showPicker() {
    if (!app.account || !currentSession()) return;
    stopPress();
    const token = ++request.current;
    setOpen(true); setCandidate(null); setError(""); setPage(0); setLoading(true); setChoices([]);
    if (!dialog.current?.open) dialog.current?.showModal();
    try {
      const pets = app.sessionSource === "http" ? await app.dependencies.accessiblePets.list() : app.state.pets;
      if (mounted.current && token === request.current && currentSession()) setChoices(pets);
    } catch (cause) {
      if (mounted.current && token === request.current && cause instanceof ApplicationError && cause.code === "UNAUTHORIZED" && app.sessionSource === "http" && currentSession()) {
        app.invalidateSession(); return;
      }
      if (mounted.current && token === request.current) setError("아이들을 불러오지 못했어요. 다시 시도해 주세요.");
    } finally {
      if (mounted.current && token === request.current) setLoading(false);
    }
  }
  function close() {
    if (busy) return;
    request.current++; stopPress(); dialog.current?.close(); setOpen(false); setCandidate(null); setError("");
    opener.current?.focus();
  }
  async function changePet() {
    if (!candidate || busy || !app.account || !currentSession() || !confirmNavigation()) return;
    const token = ++request.current, next = candidate;
    setBusy(true); setError("");
    try {
      if (app.sessionSource === "http") {
        if (!selection || !await selection.confirmForHome(next.id)) throw Error("이 아이의 공간을 확인하지 못했어요. 목록을 다시 불러와 주세요.");
      } else {
        await app.dependencies.workspace.selectPet(app.account.id, next.id);
        await app.refresh();
      }
      if (!mounted.current || token !== request.current || !currentSession()) return;
      dialog.current?.close(); setOpen(false); setCandidate(null);
      router.push(app.sessionSource === "http" ? `/home?petId=${encodeURIComponent(next.id)}` : "/home");
    } catch (cause) {
      if (mounted.current && token === request.current) setError(cause instanceof Error ? cause.message : "아이를 변경하지 못했어요. 다시 시도해 주세요.");
    } finally { if (mounted.current && token === request.current) setBusy(false); }
  }
  function goToPage(index: number) { track.current?.scrollTo({ left: index * track.current.clientWidth, behavior: "smooth" }); }
  return <>
    <button ref={opener} type="button" className={shell.homeLink} aria-current={active ? "page" : undefined}
      aria-label={`${pet?.name ?? "우리 아이"}의 홈`} aria-describedby={hint}
      aria-haspopup="dialog" aria-expanded={open}
      onPointerDown={event => {
        if (event.button !== 0 || !event.isPrimary) return;
        stopPress(); suppressClick.current = false; press.current = { x: event.clientX, y: event.clientY };
        timer.current = setTimeout(() => { suppressClick.current = true; void showPicker(); }, 500);
      }}
      onPointerMove={event => {
        if (press.current && Math.hypot(event.clientX - press.current.x, event.clientY - press.current.y) > 10) { suppressClick.current = true; stopPress(); }
      }}
      onPointerUp={stopPress} onPointerCancel={() => { suppressClick.current = true; stopPress(); }} onPointerLeave={stopPress}
      onContextMenu={event => { event.preventDefault(); suppressClick.current = true; if (!open) void showPicker(); }}
      onKeyDown={event => { if (["Enter", " ", "ArrowUp"].includes(event.key)) suppressClick.current = false; if (event.key === "ArrowUp") { event.preventDefault(); void showPicker(); } }}
      onClick={() => { if (suppressClick.current) { suppressClick.current = false; return; } if (confirmNavigation()) router.push("/home"); }}>
      <NavPetPortrait pet={pet} className={shell.homePortrait} />
      <span id={hint} hidden>길게 누르거나 위쪽 화살표 키를 누르면 다른 아이를 선택할 수 있어요.</span>
    </button>
    <dialog ref={dialog} className={s.overlay} data-mode={pet?.mode ?? "ACTIVE"} aria-labelledby={title}
      onCancel={event => { event.preventDefault(); close(); }}
      onKeyDown={event => {
        if (!candidate && ["ArrowLeft", "ArrowRight"].includes(event.key)) {
          event.preventDefault(); goToPage(Math.max(0, Math.min(pages - 1, page + (event.key === "ArrowRight" ? 1 : -1))));
        }
      }}
      onPointerDown={() => { suppressClick.current = false; }}
      onClick={event => { if (suppressClick.current) { suppressClick.current = false; return; } if (event.target === event.currentTarget) close(); }}>
      <section className={s.panel} data-confirm={Boolean(candidate)}>
        <button type="button" className={s.close} aria-label="반려동물 선택 닫기" disabled={busy} onClick={close}><Icon name="close" size={20} /></button>
        {candidate ? <>
          <NavPetPortrait pet={candidate} className={s.confirmPortrait} />
          <h2 id={title} className={s.confirmTitle}><span>{candidate.name}</span>의 공간으로 바꿀까요?</h2>
          <p className={s.caption}>이 아이와 함께한 기록을 만나보세요.</p>
          {error && <p className={s.error} role="alert">{error}</p>}
          <div className={s.actions}>
            <button type="button" disabled={busy} onClick={() => { setCandidate(null); setError(""); }}>취소</button>
            <button type="button" className={s.confirm} disabled={busy} onClick={() => void changePet()} autoFocus>{busy ? "확인 중…" : "바꾸기"}</button>
          </div>
          {error && <button type="button" className={s.retry} disabled={busy} onClick={() => void showPicker()}>목록 다시 불러오기</button>}
        </> : <>
          <h2 id={title} className={s.srOnly}>어떤 아이와 함께할까요?</h2>
          {loading ? <p className={s.empty} role="status">함께하는 아이들을 불러오고 있어요…</p> : error ?
            <div className={s.empty} role="alert"><p>{error}</p><button type="button" className={s.retry} onClick={() => void showPicker()}>다시 불러오기</button></div> : others.length ? <>
              <div ref={track} className={s.track} onScroll={event => setPage(Math.round(event.currentTarget.scrollLeft / event.currentTarget.clientWidth))} aria-label="다른 반려동물 프로필">
                {Array.from({ length: pages }, (_, index) => {
                  const group = others.slice(index * 6, index * 6 + 6);
                  return <div className={s.group} key={index}>
                    {group.map((item, i) => {
                      const angle = i * 2 * Math.PI / group.length;
                      return <button type="button" key={item.id} className={s.choice}
                        style={{ left: `${50 + 36 * Math.sin(angle)}%`, top: `${50 - 36 * Math.cos(angle)}%` }}
                        aria-label={`${item.name} 선택`} title={item.name} onClick={() => { setCandidate(item); setError(""); }}>
                        <NavPetPortrait pet={item} className={s.petPortrait} />
                      </button>;
                    })}
                  </div>;
                })}
              </div>
            </> : <p className={s.empty}>아직 함께하는 다른 아이가 없어요.</p>}
        </>}
      </section>
    </dialog>
  </>;
}
