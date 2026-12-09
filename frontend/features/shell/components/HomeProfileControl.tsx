"use client";
import { useCallback, useEffect, useId, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { Icon } from "@/components/Icon";
import { useConfirmNavigation } from "@/components/UnsavedChangesProvider";
import { useOptionalSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { NavPetPortrait, type NavigationPet } from "./NavPetPortrait";
import { HomeProfileGuide } from "./HomeProfileGuide";
import { profileOrbit } from "../utils/profileOrbit";
import shell from "./SpaceShell.module.css";
import s from "./HomeProfileControl.module.css";

type Choice = NavigationPet & { name: string };
export function HomeProfileControl({ pet, active }: { pet?: NavigationPet; active: boolean }) {
  const app = useApp(), selection = useOptionalSelectedPetContext(), router = useRouter();
  const confirmNavigation = useConfirmNavigation();
  const opener = useRef<HTMLButtonElement>(null), dialog = useRef<HTMLDialogElement>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const press = useRef<{ x: number; y: number } | null>(null), suppressClick = useRef(false);
  const request = useRef(0), mounted = useRef(false);
  const drag = useRef<{ x: number; y: number; angle: number; moved: boolean } | null>(null);
  const dragged = useRef(false);
  const title = useId(), hint = `${title}-hint`;
  const [open, setOpen] = useState(false), [loading, setLoading] = useState(false);
  const [choices, setChoices] = useState<Choice[]>([]), [candidate, setCandidate] = useState<Choice | null>(null);
  const [error, setError] = useState(""), [busy, setBusy] = useState(false), [rotation, setRotation] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [showSwipeHint, setShowSwipeHint] = useState(false);
  const [anchor, setAnchor] = useState({ x: 0, y: 0, radius: 125, size: 58, bottomClip: 24 });
  const others = choices.filter(item => item.id !== pet?.id);
  const orbit = profileOrbit(others.length, rotation);
  const measureAnchor = useCallback(() => {
    const rect = opener.current?.querySelector("span")?.getBoundingClientRect();
    if (!rect) return;
    const width = Math.min(window.innerWidth, 480), size = Math.max(54, Math.min(58, width * .15));
    setAnchor({ x: rect.x + rect.width / 2, y: rect.y + rect.height / 2,
      radius: Math.min(125, (width - size - 24) / 2), size,
      bottomClip: Math.max(0, rect.y + rect.height / 2 - (opener.current?.closest("nav")?.getBoundingClientRect().top ?? rect.y) + 4) });
  }, []);
  useEffect(() => {
    if (!open) return;
    window.addEventListener("resize", measureAnchor);
    const viewport = window.visualViewport;
    viewport?.addEventListener("resize", measureAnchor);
    return () => { window.removeEventListener("resize", measureAnchor); viewport?.removeEventListener("resize", measureAnchor); };
  }, [open, measureAnchor]);
  useEffect(() => {
    if (!open || !showSwipeHint) return;
    const timeout = setTimeout(() => setShowSwipeHint(false), 2600);
    return () => clearTimeout(timeout);
  }, [open, showSwipeHint]);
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
    setOpen(true); setShowSwipeHint(true); setCandidate(null); setError(""); setRotation(0); measureAnchor(); setLoading(true); setChoices([]);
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
  function finishRotation() {
    if (drag.current?.moved) setRotation(value => Math.max(0, Math.min(others.length - 5, Math.round(value))));
    drag.current = null; setDragging(false);
  }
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
    <HomeProfileGuide active={active} petId={pet?.id} />
    <dialog ref={dialog} className={s.overlay} data-mode={pet?.mode ?? "ACTIVE"} aria-labelledby={title}
      onCancel={event => { event.preventDefault(); close(); }}
      onKeyDown={event => {
        if (!candidate && others.length > 5 && ["ArrowLeft", "ArrowRight"].includes(event.key)) {
          event.preventDefault(); setRotation(value => Math.max(0, Math.min(others.length - 5, Math.round(value) + (event.key === "ArrowRight" ? 1 : -1))));
        }
      }}
      onPointerDown={() => { suppressClick.current = false; }}
      onClick={event => { if (suppressClick.current) { suppressClick.current = false; return; } if (event.target === event.currentTarget) close(); }}>
      <section className={s.panel} data-confirm={Boolean(candidate)}>
        <button type="button" className={candidate ? s.close : s.anchorClose}
          style={candidate ? undefined : { left: anchor.x, top: anchor.y }}
          aria-label="반려동물 선택 닫기" disabled={busy}
          onClick={() => { if (suppressClick.current) { suppressClick.current = false; return; } close(); }}>
          {candidate ? <Icon name="close" size={20} /> : <NavPetPortrait pet={pet} className={s.anchorPortrait} />}
        </button>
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
          {loading ? <p className={s.srOnly} role="status">함께하는 아이들을 불러오고 있어요…</p> : error ?
            <div className={s.empty} role="alert"><p>{error}</p><button type="button" className={s.retry} onClick={() => void showPicker()}>다시 불러오기</button></div> : others.length ? <>
              {others.length > 5 && showSwipeHint && <p role="status" className={s.swipeHint} style={{ left: anchor.x, top: anchor.y - anchor.radius - anchor.size / 2 - 32 }}>좌우로 밀어 다른 아이를 만나보세요</p>}
              <div className={s.wheel} data-dragging={dragging} aria-label="다른 반려동물 프로필"
                style={{ left: anchor.x, top: anchor.y, width: anchor.radius * 2 + anchor.size + 16, height: anchor.radius + anchor.size / 2 + 12, clipPath: `inset(-8px -8px ${anchor.bottomClip}px)` }}
                onPointerDown={event => {
                  if (event.button !== 0 || !event.isPrimary) return;
                  dragged.current = false;
                  drag.current = { x: event.clientX, y: event.clientY,
                    angle: Math.atan2(event.clientX - anchor.x, anchor.y - event.clientY), moved: false };
                }}
                onPointerMove={event => {
                  const current = drag.current;
                  if (!current) return;
                  if (!current.moved && Math.hypot(event.clientX - current.x, event.clientY - current.y) < 6) return;
                  current.moved = true; dragged.current = true;
                  event.currentTarget.setPointerCapture(event.pointerId);
                  if (others.length <= 5) return;
                  const angle = Math.atan2(event.clientX - anchor.x, anchor.y - event.clientY);
                  const delta = Math.atan2(Math.sin(angle - current.angle), Math.cos(angle - current.angle));
                  current.angle = angle; setDragging(true);
                  setRotation(value => Math.max(0, Math.min(others.length - 5, value - delta * 180 / Math.PI / 28)));
                }}
                onPointerUp={finishRotation} onPointerCancel={finishRotation}
                onClickCapture={event => {
                  if (!dragged.current) return;
                  dragged.current = false;
                  // 드래그가 만든 포인터 click만 한 번 소비한다. 키보드·보조 기술의 click은 허용한다.
                  if (event.detail > 0) { event.preventDefault(); event.stopPropagation(); }
                }}>
                {orbit.map(({ index, angle, visible, peek }) => {
                  const displayAngle = angle;
                  const item = others[index];
                  const label = `${item.name} · ${item.mode === "GARDEN" ? "기억의 정원" : "함께하는 일상"}`;
                  return <button type="button" key={item.id} className={s.choice} hidden={!visible && !peek} data-peek={peek} data-mode={item.mode}
                    style={{ width: anchor.size, height: anchor.size,
                      transform: `translate(-50%, -50%) rotate(${displayAngle}deg) translateY(-${anchor.radius}px) rotate(${-displayAngle}deg)` }}
                    aria-label={peek ? (angle < 0 ? "이전 반려동물 보기" : "다음 반려동물 보기") : `${label} 선택`} title={label} onClick={() => { if (peek) { setRotation(value => Math.max(0, Math.min(others.length - 5, Math.round(value) + Math.sign(angle)))); return; } setCandidate(item); setError(""); }}>
                    <NavPetPortrait pet={item} className={s.petPortrait} />
                  </button>;
                })}
              </div>
            </> : <p className={s.empty}>아직 함께하는 다른 아이가 없어요.</p>}
        </>}
      </section>
    </dialog>
  </>;
}
