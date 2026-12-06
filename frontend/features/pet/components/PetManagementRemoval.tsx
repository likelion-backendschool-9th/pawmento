"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";

import { useApp } from "@/app/AppProvider";
import { useOptionalSelectedPetContext } from "../hooks/SelectedServerPet";
import type { ManagedPet } from "../types/ManagedPet";
import { createPetRemovalFlow, type LastPetRemoval, type PetRemovalError } from "../utils/petManagementRemoval";
import { petRemovalHold } from "../utils/petRemovalHold";
import styles from "./PetManagementRemoval.module.css";

const limitNotice = "함께하는 반려동물이 없으면 커뮤니티와 기록 같은 일반 기능을 이용할 수 없어요. 등록하거나 초대로 참여할 수 있어요.";

// 마지막 반려동물 확인창 문구 (#708-R1 확인창 문구와 시안)
const lastPetCopy: Record<LastPetRemoval, { title: string; body: string[]; action: string }> = {
  delete: {
    title: "마지막 반려동물을 삭제할까요?",
    body: [limitNotice, "소중한 기록과 사진은 삭제하기 전에 미리 저장해 주세요."],
    action: "삭제하기",
  },
  transfer: {
    title: "마지막 반려동물을 내 목록에서 제거할까요?",
    body: ["가장 먼저 가입한 가족이 소유권을 이어받고 기록과 사진은 그대로 남아요. 필요한 기록과 사진은 제거 전에 미리 저장해 주세요.", limitNotice],
    action: "제거하기",
  },
};

export function PetManagementRemoval({ pet, href, onReload, onRemoved }: {
  pet: ManagedPet;
  href: string;
  onReload: () => void;
  onRemoved: () => void;
}) {
  const app = useApp();
  const router = useRouter();
  const selection = useOptionalSelectedPetContext();
  const active = useRef(false);
  const removeButton = useRef<HTMLButtonElement>(null);
  const restoreFocus = useRef(false);
  const answer = useRef<(confirmed: boolean) => void>(undefined);
  const [flow] = useState(createPetRemovalFlow);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<PetRemovalError>();
  const [previewError, setPreviewError] = useState("");
  const [lastPet, setLastPet] = useState<LastPetRemoval>();
  const [removed, setRemoved] = useState(false);

  useLayoutEffect(() => {
    active.current = true;
    return () => {
      active.current = false;
      answer.current?.(false);
      // 이동했거나 다른 화면으로 나가 관리 상세가 닫히면 붙잡아 둔 것을 푼다
      petRemovalHold.release(pet.id);
    };
  }, [pet.id]);

  // 확인창을 닫으면 요청 중 표시가 풀린 뒤 제거 버튼으로 초점을 돌려준다 (#708-S5)
  useEffect(() => {
    if (busy || !restoreFocus.current) return;
    restoreFocus.current = false;
    removeButton.current?.focus();
  }, [busy]);

  function closeLastPet(confirmed: boolean) {
    if (!confirmed) restoreFocus.current = true;
    setLastPet(undefined);
    answer.current?.(confirmed);
    answer.current = undefined;
  }

  const actions = {
    isCurrent: () => active.current && Boolean(app.account && app.isHttpSessionCurrent(app.account.id, app.sessionGeneration)),
    hasFamily: async () => (await app.dependencies.family.list(pet.id)).members.length > 0,
    listAccessiblePetIds: async () => (await app.dependencies.accessiblePets.list()).map(({ id }) => id),
    confirm: (message: string) => window.confirm(message),
    confirmLast: (kind: LastPetRemoval) => new Promise<boolean>((resolve) => {
      answer.current = resolve;
      setLastPet(kind);
    }),
    deletePet: () => app.dependencies.petManagement.remove(pet.id),
    getManagedPet: () => app.dependencies.petManagement.get(pet.id),
    getAccessiblePet: () => app.dependencies.accessiblePets.get(pet.id),
    denyAccess: () => selection?.denyAccess(pet.id),
    holdDetail: () => petRemovalHold.hold(pet.id),
    closeDetail: () => {
      setRemoved(true);
      onRemoved();
    },
    onRemoved: (destination: "/welcome" | "/pets") => {
      app.notify("내 관리 목록에서 제거했어요.");
      router.replace(destination);
    },
    onReload,
    setBusy,
    setFailure,
    setPreviewError,
  };

  return <div>
    {removed && busy && <p className="loading-bar" role="status">남은 반려동물 목록을 확인하고 있어요…</p>}
    {!removed && <button ref={removeButton} className="text-link danger" type="button" disabled={busy || Boolean(failure)}
      onClick={() => void flow.remove(pet, actions)}>
      {busy ? "프로필을 확인하고 있어요…" : "관리 목록에서 프로필 제거"}
    </button>}
    {previewError && <p className="error" role="alert">{previewError}</p>}
    {failure && <div className="error" role="alert">
      <p>{failure.message}</p>
      {failure.status === "login-required" &&
        <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>로그인</Link>}
      {(failure.status === "missing" || (removed && failure.status === "forbidden")) &&
        <Link className="text-link" href="/pets">관리 목록 확인</Link>}
      {/* 접근을 잃어 상세를 닫았으면 이 프로필을 다시 확인하지 않고 관리 목록으로 안내한다 (#814 재리뷰) */}
      {!removed && (failure.status === "conflict" || failure.status === "unconfirmed" || failure.status === "forbidden") &&
        <button type="button" className="text-link" disabled={busy} onClick={() => void flow.checkLatest(actions)}>최신 프로필 확인</button>}
      {failure.status === "list-unconfirmed" &&
        <button type="button" className="text-link" disabled={busy} onClick={() => void flow.recheckList(actions)}>목록 다시 확인</button>}
    </div>}
    {lastPet && <LastPetDialog kind={lastPet} onClose={closeLastPet} />}
  </div>;
}

function LastPetDialog({ kind, onClose }: { kind: LastPetRemoval; onClose: (confirmed: boolean) => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const description = useId();
  const copy = lastPetCopy[kind];

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);

  return <dialog ref={dialog} className="dialog" aria-labelledby={title} aria-describedby={description}
    onCancel={(event) => { event.preventDefault(); onClose(false); }}>
    <h2 id={title}>{copy.title}</h2>
    <div id={description} className={styles.body}>{copy.body.map((line) => <p key={line}>{line}</p>)}</div>
    <div className="dialog-actions">
      <button type="button" autoFocus className="button secondary" onClick={() => onClose(false)}>취소</button>
      <button type="button" className="button destructive" onClick={() => onClose(true)}>{copy.action}</button>
    </div>
  </dialog>;
}
