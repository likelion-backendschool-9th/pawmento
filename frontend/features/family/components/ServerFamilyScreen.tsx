"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { Icon } from "@/components/Icon";
import { RecordActionButton } from "@/components/RecordAction";
import type { ServerPet } from "../../pet/types/ServerPet";
import { NavPetPortrait } from "../../shell/components/NavPetPortrait";
import s from "./ServerFamilyScreen.module.css";
import { messageOf } from "../../shell/utils/presentation";
import type { FamilyList, FamilyMemberRow, FamilyPerson } from "../types/serverFamily";
import { createInviteCodeRestore, forgetInviteCode, rememberInviteCode, type InviteCodeStore } from "../utils/inviteCodeMemory";

type LoadError = { message: string; retry: boolean };
type IssuedInvite = { code: string; receivedAt: number; deadline: number };
// 확인 팝업의 대상. 소유주가 누군가를 내보내거나, 가족이 스스로 나간다
type Confirm = { kind: "remove"; member: FamilyMemberRow } | { kind: "leave" };

const inviteLifetimeMs = 10 * 60 * 1_000;

// 사생활 보호 모드처럼 저장소를 열 수 없으면 null이다. 그때는 초대 코드를 기억하지 않는다 (#1079)
// 브라우저 전역은 utils가 아니라 화면에서만 쓴다 (#52-S9 경계 규칙)
function browserStore(): InviteCodeStore | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

const dateTime = (iso: string) =>
  new Intl.DateTimeFormat("ko-KR", {
    month: "long",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
    timeZone: "Asia/Seoul",
  }).format(new Date(iso));

export function ServerFamilyScreen() {
  const { managedPetId: petId } = useParams<{ managedPetId: string }>();
  const { account } = useApp();
  // 계정이나 반려동물이 바뀌면 새로 그려서 앞의 목록·초대 코드가 남지 않게 한다
  return <FamilyBody key={`${account?.id ?? "none"}:${petId}`} petId={petId} />;
}

function FamilyBody({ petId }: { petId: string }) {
  const { account, sessionReady, sessionSource, dependencies, notify } = useApp();
  const router = useRouter();
  const [family, setFamily] = useState<FamilyList | null>(null);
  const [pet, setPet] = useState<ServerPet>();
  const [error, setError] = useState<LoadError | null>(null);
  const [loginRequired, setLoginRequired] = useState(false);
  const [invite, setInvite] = useState<IssuedInvite | null>(null);
  const [copyError, setCopyError] = useState("");
  const [copyToast, setCopyToast] = useState<{ text: string }>();
  const [issueError, setIssueError] = useState("");
  const [busy, setBusy] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [confirm, setConfirm] = useState<Confirm | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const inviteDialog = useRef<HTMLDialogElement>(null);
  const [actionError, setActionError] = useState("");
  const href = `/pets/manage/${encodeURIComponent(petId)}/family`;
  const server = sessionReady && sessionSource === "http" && !!account;
  const accountId = account?.id ?? "";
  // 기억한 코드의 확인과 새 발급·내보내기의 순서를 맞춘다 (#1084 리뷰)
  const [inviteRestore] = useState(createInviteCodeRestore);

  // 상태는 서버 응답이 온 뒤의 콜백에서만 바꾼다
  useEffect(() => {
    if (!server) return;
    let active = true;
    dependencies.family.list(petId).then(
      (result) => {
        if (!active) return;
        setFamily(result);
        // 소유주면 이 브라우저에 기억한 코드를 서버에 다시 확인해, 남아 있으면 같은 코드를 보여 준다 (#1079, 12/9 QA)
        // 확인하는 사이 새 코드를 만들면 늦게 온 결과는 버린다 (#1084 리뷰)
        if (result.owner.memberId === accountId) {
          const requestedAt = performance.now();
          inviteRestore.restore(browserStore(), accountId, petId, Date.now(),
            (code) => dependencies.family.checkCode(petId, code)).then(
            (restored) => {
              if (active && restored)
                setInvite({ code: restored.code, receivedAt: performance.now(), deadline: requestedAt + restored.remainingMs });
            },
            () => {
              // 확인하지 못하면 기억한 코드를 보여 주지 않는다. 새로 만들면 예전 코드는 서버에서 지워진다
            },
          );
        }
        void dependencies.accessiblePets.get(petId).then(
          (profile) => { if (active) setPet(profile); },
          () => { if (active) setPet(undefined); },
        );
      },
      (cause) => {
        if (!active) return;
        if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") {
          setLoginRequired(true);
          return;
        }
        // 403·404는 다시 불러도 같으므로 다시 시도를 보이지 않는다
        const final = cause instanceof ApplicationError && (cause.code === "FORBIDDEN" || cause.code === "NOT_FOUND");
        setError({ message: messageOf(cause), retry: !final });
      },
    );
    return () => {
      active = false;
    };
  }, [server, dependencies, petId, attempt, accountId, inviteRestore]);

  // 대상이 정해져 내용이 그려진 뒤에 팝업을 연다
  useEffect(() => {
    if (confirm) dialog.current?.showModal();
  }, [confirm]);

  useEffect(() => {
    if (!copyToast) return;
    const timer = window.setTimeout(() => setCopyToast(undefined), 6_000);
    return () => window.clearTimeout(timer);
  }, [copyToast]);

  async function issue() {
    // 진행 중인 복원 확인이 새 코드를 예전 코드로 덮지 않게 한다 (#1084 리뷰)
    inviteRestore.invalidate();
    setBusy(true);
    setIssueError("");
    setCopyError("");
    setCopyToast(undefined);
    try {
      const requestedAt = performance.now();
      const { code, expiresAt, remainingValidityMs } = await dependencies.family.issueCode(petId);
      // 화면을 나갔다 들어와도 같은 코드를 보여 주려고 이 브라우저에 기억한다 (#1079)
      rememberInviteCode(browserStore(), accountId, petId, { code, expiresAt });
      // 요청 전체 시간을 빼면 응답이 늦게 와도 서버 만료를 넘겨 복사할 수 없다.
      // 배포 중 구 서버가 남은 시간을 보내지 않으면 발급 요청부터 기존 유효 기간을 잰다.
      const deadline = requestedAt + (remainingValidityMs ?? inviteLifetimeMs);
      setInvite({ code, receivedAt: performance.now(), deadline });
    } catch (cause) {
      setIssueError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }

  const checkCode = dependencies.family.checkCode;
  const checkInvite = useCallback(
    (code: string, signal?: AbortSignal) => checkCode(petId, code, signal),
    [checkCode, petId],
  );

  // 새로: 소유주가 가족을 내보낸다. 끝나면 목록을 다시 불러온다
  async function removeMember(memberId: string) {
    // 내보내면 서버가 코드를 모두 지운다. 진행 중인 복원 결과도 버린다
    inviteRestore.invalidate();
    setBusy(true);
    setActionError("");
    try {
      await dependencies.family.removeMember(petId, memberId);
      setInvite(null);
      // 내보내면 서버가 이 반려동물의 초대 코드를 모두 지운다. 기억한 코드도 함께 지운다 (#1079)
      forgetInviteCode(browserStore(), accountId, petId);
      setCopyError("");
      setCopyToast(undefined);
      dialog.current?.close();
      setAttempt((n) => n + 1);
    } catch (cause) {
      setActionError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }

  // 새로: 가족이 스스로 나간다. 나가면 이 화면을 볼 수 없으니 목록으로 간다
  async function leave() {
    setBusy(true);
    setActionError("");
    try {
      await dependencies.family.leave(petId);
      notify("가족에서 나왔어요.");
      router.push("/pets");
    } catch (cause) {
      setActionError(messageOf(cause));
      setBusy(false);
    }
  }

  if (!sessionReady) {
    return <p className="loading-bar" role="status">로그인 상태를 확인하고 있어요…</p>;
  }
  if (!server || loginRequired) {
    return (
      <div className="error" role="alert">
        <span>가족을 보려면 로그인해 주세요.</span>{" "}
        <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>로그인</Link>
      </div>
    );
  }
  if (error) {
    return (
      <div className="error" role="alert">
        <span>{error.message}</span>{" "}
        {error.retry && (
          <button type="button" className="text-link" onClick={() => { setError(null); setAttempt((n) => n + 1); }}>
            다시 시도
          </button>
        )}
      </div>
    );
  }
  if (!family) {
    return <p className="loading-bar" role="status">가족을 불러오고 있어요…</p>;
  }

  const isOwner = family.owner.memberId === account?.id;

  function actionFor(member: FamilyMemberRow) {
    if (!member.memberId) return null;
    const isMe = member.memberId === account?.id;
    if (!isOwner && !isMe) return null;
    return (
      <button
        type="button"
        className={`${s.action} ${s.memberAction}`}
        disabled={busy}
        onClick={() => {
          setActionError("");
          setConfirm(isMe ? { kind: "leave" } : { kind: "remove", member });
        }}
      >
        {isMe ? "나가기" : "내보내기"}
      </button>
    );
  }

  return (
    <>
      <div className={s.page}>
        <header className={s.heading}>
          <p className={s.label} lang="en">FAMILY</p>
          <div className={s.titleRow}>
            <h1>함께 기록하는 가족</h1>
            {/* 초대 코드는 소유주만 만든다 (#1079) */}
            {isOwner && (
              <RecordActionButton
                icon="plus"
                aria-haspopup="dialog"
                onClick={() => inviteDialog.current?.showModal()}
              >
                가족 초대
              </RecordActionButton>
            )}
          </div>
        </header>
        <section className={s.card} aria-label="가족 구성원">
          <div className={s.profile}>
            <NavPetPortrait pet={pet} className={s.portrait} />
            <h2>{pet?.name ?? "반려동물"}</h2>
            <span className={s.count}>{1 + family.members.length}명</span>
          </div>
          <PersonRow person={family.owner} role="보호자" />
          {family.members.map((member, index) => (
            <PersonRow
              key={member.memberId ?? `unknown-${index}`}
              person={member}
              note={`${dateTime(member.joinedAt)}부터 함께`}
              role="가족"
              action={actionFor(member)}
            />
          ))}
          {actionError && <p className="error" role="alert">{actionError}</p>}
        </section>
      </div>
      <dialog
        ref={inviteDialog}
        className={`dialog ${s.inviteDialog}`}
        aria-labelledby="family-invite-title"
        onClick={(event) => {
          if (event.target === event.currentTarget) event.currentTarget.close();
        }}
      >
        <div className={s.invite}>
          <header className={s.inviteHeader}>
            <div className={s.inviteIdentity}>
              <span className={s.inviteIcon}><Icon name="users" size={20} /></span>
              <h2 id="family-invite-title">가족 초대</h2>
            </div>
            <button
              type="button"
              className={s.closeInvite}
              aria-label="가족 초대 닫기"
              onClick={() => inviteDialog.current?.close()}
            >
              <Icon name="close" size={18} />
            </button>
          </header>
          {invite ? (
            <GeneratedInviteCode
              key={invite.receivedAt}
              invite={invite}
              busy={busy}
              checkInvite={checkInvite}
              onCopied={() => setCopyToast({ text: "코드를 복사했어요." })}
              onCopyError={setCopyError}
              onIssue={issue}
            />
          ) : (
            <div className={s.codeBox}>
              <div className={s.codeValue}>
                <span className={s.codePlaceholder} aria-hidden="true">········</span>
                <span className="visually-hidden">초대 코드 발급 전</span>
              </div>
              <button type="button" className={s.action} disabled={busy} onClick={() => void issue()}>
                <Icon name="plus" size={15} />
                코드 생성
              </button>
            </div>
          )}
          <p>
            받은 사람은 ‘초대 코드로 참여’에서 입력해 주세요.
            <br />
            코드가 남아 있는 동안은 이 화면에 다시 와도 같은 코드가 보여요.
          </p>
          {copyError && <p role="status">{copyError}</p>}
          {issueError && <p className="error" role="alert">{issueError}</p>}
        </div>
        {copyToast && (
          <div className="toast" role="status">
            {copyToast.text}
          </div>
        )}
      </dialog>
      <dialog
        ref={dialog}
        className={`dialog ${s.memberDialog}`}
        onClose={() => setConfirm(null)}
        onCancel={(event) => { if (busy) event.preventDefault(); }}
      >
        {confirm?.kind === "remove" && (
          <>
            <h2>{confirm.member.nickname ?? "이 회원"}님을 가족에서 내보낼까요?</h2>
            <p>
              내보낸 가족은 이 친구의 기록을 더 볼 수 없어요. 이 반려동물의 초대 코드도 모두 사용할 수 없게 돼요.
              <br />
              다시 함께하려면 새 초대 코드가 필요해요.
            </p>
          </>
        )}
        {confirm?.kind === "leave" && (
          <>
            <h2>가족에서 나갈까요?</h2>
            <p>
              나가면 이 친구의 기록을 더 볼 수 없고, 내가 만든 초대 코드도 함께 사라져요.
              <br />
              다시 함께하려면 새 초대 코드가 필요해요.
            </p>
          </>
        )}
        {actionError && <p className="error" role="alert">{actionError}</p>}
        <div className="dialog-actions">
          <button
            type="button"
            autoFocus
            className="button secondary"
            disabled={busy}
            onClick={() => dialog.current?.close()}
          >
            취소
          </button>
          <button
            type="button"
            className="button destructive"
            disabled={busy}
            onClick={() => {
              if (confirm?.kind === "remove" && confirm.member.memberId) void removeMember(confirm.member.memberId);
              if (confirm?.kind === "leave") void leave();
            }}
          >
            {busy ? "처리하는 중…" : confirm?.kind === "leave" ? "나가기" : "내보내기"}
          </button>
        </div>
      </dialog>
    </>
  );
}

function GeneratedInviteCode({ invite, busy, checkInvite, onCopied, onCopyError, onIssue }: {
  invite: IssuedInvite;
  busy: boolean;
  checkInvite: (code: string, signal?: AbortSignal) => Promise<number>;
  onCopied: () => void;
  onCopyError: (message: string) => void;
  onIssue: () => Promise<void>;
}) {
  const { code } = invite;
  const deadline = useRef(invite.deadline);
  const [remaining, setRemaining] = useState(
    () => Math.max(0, Math.ceil((invite.deadline - invite.receivedAt) / 1_000)),
  );
  const [copying, setCopying] = useState(false);
  const copyButton = useRef<HTMLButtonElement>(null);
  const issueButton = useRef<HTMLButtonElement>(null);
  const moveFocusOnExpiry = useRef(false);
  const active = remaining > 0;

  const updateRemaining = useCallback(() => {
    const secondsLeft = Math.max(0, Math.ceil((deadline.current - performance.now()) / 1_000));
    if (secondsLeft === 0 && document.activeElement === copyButton.current) {
      moveFocusOnExpiry.current = true;
    }
    setRemaining(secondsLeft);
    return secondsLeft > 0;
  }, []);

  const verify = useCallback(async (signal?: AbortSignal) => {
    if (!updateRemaining()) return false;
    const startedAt = performance.now();
    const startedAtOnDevice = Date.now();
    const validityMs = await checkInvite(code, signal);
    if (signal?.aborted) return false;
    // 응답을 기다리는 동안 절전했을 수 있으므로 그 응답으로는 복사를 허용하지 않는다.
    const elapsedDifference = (Date.now() - startedAtOnDevice) - (performance.now() - startedAt);
    if (validityMs > 0 && Math.abs(elapsedDifference) > 2_000) {
      throw new Error("초대 코드의 유효 시간을 다시 확인해야 해요.");
    }
    deadline.current = Math.min(deadline.current, startedAt + validityMs);
    return updateRemaining();
  }, [checkInvite, code, updateRemaining]);

  useEffect(() => {
    if (!active) return;
    const controller = new AbortController();
    let checking = false;
    function refresh() {
      if (checking || document.hidden || !copyButton.current?.closest("dialog")?.open) return;
      checking = true;
      void verify(controller.signal).catch(() => {
        // 복사할 때 서버 확인을 다시 시도한다.
      }).finally(() => { checking = false; });
    }
    let clockOffset = Date.now() - performance.now();
    const timer = window.setInterval(() => {
      if (!updateRemaining()) return;
      // 절전과 시계 변경을 구분하기 어려우므로 시계 차이가 바뀌면 서버에 확인한다.
      const currentOffset = Date.now() - performance.now();
      if (Math.abs(currentOffset - clockOffset) > 2_000) refresh();
      clockOffset = currentOffset;
    }, 1_000);
    window.addEventListener("focus", refresh);
    window.addEventListener("pageshow", refresh);
    document.addEventListener("visibilitychange", refresh);
    document.addEventListener("resume", refresh);
    return () => {
      controller.abort();
      window.clearInterval(timer);
      window.removeEventListener("focus", refresh);
      window.removeEventListener("pageshow", refresh);
      document.removeEventListener("visibilitychange", refresh);
      document.removeEventListener("resume", refresh);
    };
  }, [active, updateRemaining, verify]);

  async function copy() {
    if (busy || copying || !updateRemaining()) return;
    setCopying(true);
    onCopyError("");
    const value = verify().then((valid) => valid && copyButton.current?.closest("dialog")?.open ? code : null);
    const write = async () => {
      // Safari에서는 클릭 이벤트 안에서 쓰기를 시작하고 검증 후에 클립보드 데이터를 넘긴다.
      if (typeof ClipboardItem !== "undefined" && navigator.clipboard?.write) {
        const text = value.then((verified) => {
          if (verified === null) throw new Error("초대 코드를 복사할 수 없어요.");
          return new Blob([verified], { type: "text/plain" });
        });
        const writeItem = async () => navigator.clipboard.write([new ClipboardItem({ "text/plain": text })]);
        await Promise.all([text, writeItem()]);
      } else {
        const verified = await value;
        if (verified !== null) await navigator.clipboard.writeText(verified);
      }
    };
    const [validation, clipboard] = await Promise.allSettled([value, write()]);
    setCopying(false);
    if (!copyButton.current?.closest("dialog")?.open) return;
    if (validation.status === "rejected") {
      onCopyError("초대 코드를 확인하지 못했어요. 다시 눌러 주세요.");
    } else if (validation.value !== null) {
      if (clipboard.status === "fulfilled") onCopied();
      else onCopyError("복사하지 못했어요. 코드를 직접 옮겨 적어 주세요.");
    }
  }

  const minutes = Math.floor(remaining / 60);
  const seconds = remaining % 60;
  const duration = minutes > 0 ? `${minutes}분 ${seconds}초` : `${seconds}초`;

  useEffect(() => {
    if (!active && moveFocusOnExpiry.current) {
      moveFocusOnExpiry.current = false;
      issueButton.current?.focus();
    }
  }, [active]);

  return (
    <div className={s.codeBox}>
      {active ? (
        <>
          <button
            ref={copyButton}
            type="button"
            className={`${s.codeValue} ${s.copyCode}`}
            autoFocus
            aria-label={`초대 코드 복사 ${code}`}
            aria-disabled={busy || copying}
            onClick={() => void copy()}
          >
            <code>{code}</code>
            <Icon name="copy" size={15} />
          </button>
          <div className={s.expiry}>
            <span>남은 시간</span>
            <strong>{duration}</strong>
          </div>
        </>
      ) : (
        <>
          <div className={`${s.codeValue} ${s.expiredCode}`} role="status">만료된 코드입니다</div>
          <button
            ref={issueButton}
            type="button"
            className={s.action}
            disabled={busy}
            onClick={() => void onIssue()}
          >
            <Icon name="plus" size={15} />
            코드 생성
          </button>
        </>
      )}
    </div>
  );
}

function PersonRow({ person, note, role, action }: {
  person: FamilyPerson;
  note?: string;
  role: "보호자" | "가족";
  action?: React.ReactNode;
}) {
  const name = person.nickname ?? "알 수 없는 회원";
  return (
    <div className={s.member}>
      <span className={s.avatar} aria-hidden="true">{Array.from(name)[0]}</span>
      <div className={s.memberInfo}>
        <strong className={s.memberName}>{name}{person.tag && <span> #{person.tag}</span>}</strong>
        <div className={s.memberDetails}>
          <span className={s.role}>{role}</span>
          {note && <small>{note}</small>}
        </div>
      </div>
      {action}
    </div>
  );
}
