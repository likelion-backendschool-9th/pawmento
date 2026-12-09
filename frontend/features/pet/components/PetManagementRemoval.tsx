"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";

import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { useOptionalSelectedPetContext } from "../hooks/SelectedServerPet";
import type { ManagedPet } from "../types/ManagedPet";
import {
  createPetRemovalFlow, lostListUnconfirmed, recheckSelectionAfterRemoval, selectionUnconfirmed,
  type LastPetRemoval, type PetRemovalError,
} from "../utils/petManagementRemoval";
import { petRemovalHold } from "../utils/petRemovalHold";
import listStyles from "./PetManagementList.module.css";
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

/** 관리 카드의 삭제. 진행 상태는 목록 화면이 갖는다. 204 뒤 그 카드가 목록에서 빠져도
 * 목록 확인·완료 알림·'목록 다시 확인'이 이어지게 하기 위해서다 (#870). 한 번에 한 아이만 제거한다 */
export function usePetCardRemoval(reloadList: () => void) {
  const app = useApp();
  const router = useRouter();
  const selection = useOptionalSelectedPetContext();
  const active = useRef(false);
  const held = useRef<string | null>(null);
  const buttons = useRef(new Map<string, HTMLButtonElement>());
  const restoreFocus = useRef<string | null>(null);
  const answer = useRef<(confirmed: boolean) => void>(undefined);
  const [flow] = useState(createPetRemovalFlow);
  const [target, setTarget] = useState<ManagedPet>();
  const [busy, setBusy] = useState(false);
  // 오류는 카드마다 둔다. 다른 카드를 열었다 취소해도 그 카드의 '최신 프로필 확인'을 거치기 전에는 다시 삭제할 수 없다 (#85-S26, #887 리뷰)
  const [failures, setFailures] = useState<Record<string, PetRemovalError>>({});
  const [previewErrors, setPreviewErrors] = useState<Record<string, string>>({});
  const [lastPet, setLastPet] = useState<LastPetRemoval>();
  // 접근을 잃어 카드를 뺀 아이. 안내와 '목록 다시 확인'은 카드 아래가 아니라 목록 위에서 이 아이 기준으로 이어 간다
  const [removedPet, setRemovedPet] = useState<ManagedPet>();

  // 붙잡기는 목록 화면의 수명에 묶는다. 다른 화면으로 나가거나 첫 시작 화면으로 이동해 목록이 닫히면 푼다
  useLayoutEffect(() => {
    active.current = true;
    return () => {
      active.current = false;
      answer.current?.(false);
      if (held.current !== null) petRemovalHold.release(held.current);
      held.current = null;
    };
  }, []);

  // 확인을 취소하면 요청 중 표시가 풀린 뒤 그 카드의 삭제 버튼으로 초점을 돌려준다 (#85-S23, #708-S5)
  useEffect(() => {
    if (busy || restoreFocus.current === null) return;
    buttons.current.get(restoreFocus.current)?.focus();
    restoreFocus.current = null;
  }, [busy]);

  function release() {
    if (held.current !== null) petRemovalHold.release(held.current);
    held.current = null;
  }

  function setFailureOf(petId: string, error: PetRemovalError | undefined) {
    setFailures((previous) => {
      if (!error && !(petId in previous)) return previous;
      const next = { ...previous };
      if (error) next[petId] = error;
      else delete next[petId];
      return next;
    });
  }

  function setPreviewErrorOf(petId: string, message: string) {
    setPreviewErrors((previous) => {
      if (!message && !(petId in previous)) return previous;
      const next = { ...previous };
      if (message) next[petId] = message;
      else delete next[petId];
      return next;
    });
  }

  // 그 아이의 확인 절차를 끝냈다. 다른 카드의 오류는 그대로 둔다
  function clear(petId: string) {
    setFailureOf(petId, undefined);
    setPreviewErrorOf(petId, "");
    setRemovedPet((previous) => previous?.id === petId ? undefined : previous);
    setTarget((previous) => previous?.id === petId ? undefined : previous);
  }

  // /pets에 머문 채, 제거로 공통 선택이 흔들렸을 때만 진입 때와 같이 다시 확인한다. 최신 확인까지 끝나면 붙잡기를 풀고 목록을 다시 읽는다.
  // 최신 확인이 조회 실패면 /pets를 연 채 다시 확인할 수 있게 남긴다. 204를 받은 경우에만 '프로필은 제거했어요'로 안내한다 (#870-S1·S2, #887 리뷰)
  async function settleOnList(petId: string, removed: boolean) {
    if (selection && await recheckSelectionAfterRemoval(selection, petId, () => active.current) === "failed") {
      if (active.current) setFailureOf(petId, removed ? selectionUnconfirmed : lostListUnconfirmed);
      return false;
    }
    if (!active.current) return false;
    release();
    clear(petId);
    reloadList();
    return true;
  }

  function closeLastPet(confirmed: boolean) {
    if (!confirmed && target) restoreFocus.current = target.id;
    setLastPet(undefined);
    answer.current?.(confirmed);
    answer.current = undefined;
  }

  function actionsFor(pet: ManagedPet) {
    return {
      isCurrent: () => active.current && Boolean(app.account && app.isHttpSessionCurrent(app.account.id, app.sessionGeneration)),
      hasFamily: async () => (await app.dependencies.family.list(pet.id)).members.length > 0,
      listAccessiblePetIds: async () => (await app.dependencies.accessiblePets.list()).map(({ id }) => id),
      confirm: (message: string) => {
        const confirmed = window.confirm(message);
        if (!confirmed) restoreFocus.current = pet.id;
        return confirmed;
      },
      confirmLast: (kind: LastPetRemoval) => new Promise<boolean>((resolve) => {
        answer.current = resolve;
        setLastPet(kind);
      }),
      deletePet: () => app.dependencies.petManagement.remove(pet.id),
      getManagedPet: () => app.dependencies.petManagement.get(pet.id),
      getAccessiblePet: () => app.dependencies.accessiblePets.get(pet.id),
      denyAccess: () => selection?.denyAccess(pet.id),
      holdList: () => {
        held.current = pet.id;
        petRemovalHold.hold(pet.id);
      },
      closeCard: () => setRemovedPet(pet),
      // 완료 알림은 이동하거나 목록을 다시 확인했을 때 한 번만 띄운다. 선택 재확인에 실패하면 띄우지 않는다 (#708-R2)
      onRemoved: async (destination: "/welcome" | "/pets") => {
        if (destination === "/welcome") {
          app.notify("내 관리 목록에서 제거했어요.");
          router.replace(destination);
        } else if (await settleOnList(pet.id, true)) app.notify("내 관리 목록에서 제거했어요.");
      },
      // 최신 프로필이 있으면 관리 목록을 다시 읽는다. 다시 삭제하려면 확인부터 시작한다 (#85-S24)
      onReload: () => {
        clear(pet.id);
        reloadList();
      },
      setBusy,
      setFailure: (error: PetRemovalError | undefined) => setFailureOf(pet.id, error),
      setPreviewError: (message: string) => setPreviewErrorOf(pet.id, message),
    };
  }

  function remove(pet: ManagedPet) {
    setTarget(pet);
    void flow.remove(pet, actionsFor(pet));
  }

  // 대상 없음·권한 상실로 카드를 뺐으면 그 아이를 다시 조회하지 않고 관리 목록을 다시 확인한다.
  // 204를 받지 않았으므로 완료 알림을 띄우지 않는다 (#85-S25·S26)
  function checkList(petId: string) {
    setBusy(true);
    void settleOnList(petId, false).finally(() => { if (active.current) setBusy(false); });
  }

  const removed = removedPet !== undefined;

  function button(pet: ManagedPet) {
    const mine = target?.id === pet.id;
    return <button type="button"
      ref={(element) => { if (element) buttons.current.set(pet.id, element); else buttons.current.delete(pet.id); }}
      className={`button secondary full ${listStyles.manageButton} ${listStyles.deleteButton}`}
      aria-label={`${pet.name} 프로필 삭제`}
      disabled={busy || removed || Boolean(failures[pet.id])}
      onClick={() => remove(pet)}>
      <Icon name="trash" size={16} />{busy && mine ? "확인 중…" : "삭제"}
    </button>;
  }

  // 204 전의 실패(409·403·401·결과 불명확)와 확인 전 실패는 그 카드 아래에 보인다
  function cardNotice(pet: ManagedPet) {
    const failure = failures[pet.id];
    const previewError = previewErrors[pet.id];
    if (removedPet?.id === pet.id || (!previewError && !failure)) return null;
    return <div className={listStyles.actionNotice}>
      {previewError && <p className="error" role="alert">{previewError}</p>}
      {failure && <div className="error" role="alert">
        <p>{failure.message}</p>
        {failure.status === "login-required" &&
          <Link className="text-link" href="/sign-in?returnTo=%2Fpets">로그인</Link>}
        {(failure.status === "conflict" || failure.status === "unconfirmed" || failure.status === "forbidden") &&
          <button type="button" className="text-link" disabled={busy || removed}
            onClick={() => { setTarget(pet); void flow.checkLatest(actionsFor(pet)); }}>최신 프로필 확인</button>}
      </div>}
    </div>;
  }

  // 카드를 뺀 뒤 목록 확인이 실패하면 목록 위에 알린다. 목록을 다시 읽거나 탭 복귀로 선택을 다시 확인해도 남는다 (#708-S7)
  function listNotice() {
    if (!removedPet) return null;
    const failure = failures[removedPet.id];
    return <>
      {busy && <p className="visually-hidden" role="status">남은 반려동물 목록을 확인하고 있어요…</p>}
      {failure && <div className="error" role="alert">
        <p>{failure.message}</p>
        {failure.status === "login-required" &&
          <Link className="text-link" href="/sign-in?returnTo=%2Fpets">로그인</Link>}
        {failure.status === "list-unconfirmed" &&
          <button type="button" className="text-link" disabled={busy}
            onClick={() => void flow.recheckList(actionsFor(removedPet))}>목록 다시 확인</button>}
        {(failure.status === "missing" || failure.status === "forbidden" || failure.status === "lost-list-unconfirmed") &&
          <button type="button" className="text-link" disabled={busy} onClick={() => checkList(removedPet.id)}>관리 목록 확인</button>}
      </div>}
    </>;
  }

  function dialog() {
    return lastPet ? <LastPetDialog kind={lastPet} onClose={closeLastPet} /> : null;
  }

  return { removedId: removedPet?.id, button, cardNotice, listNotice, dialog };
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
