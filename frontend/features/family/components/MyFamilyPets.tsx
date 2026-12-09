"use client";

import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetSelectButton } from "../../pet/components/ServerPetSelectButton";
import { useRouter } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { EmptyPetMode } from "../../pet/components/PetManagementTabs";
import { PetManagementCard } from "../../pet/components/PetManagementCard";
import s from "../../pet/components/PetManagementList.module.css";
import { messageOf } from "../../shell/utils/presentation";
import type { ServerPet } from "../../pet/types/ServerPet";
import { lostListUnconfirmed, selectionUnconfirmed } from "../../pet/utils/petManagementRemoval";
import { petRemovalHold } from "../../pet/utils/petRemovalHold";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { leaveFamilyPet, reloadAfterFamilyLeave } from "../utils/leaveFamilyPet";

export function MyFamilyPets({ mode, showEmpty = false }: { mode: ServerPet["mode"]; showEmpty?: boolean }) {
  const { account, dependencies, isHttpSessionCurrent, notify, sessionGeneration } = useApp();
  const router = useRouter();
  const selection = useSelectedPetContext();
  const { expire } = selection;
  const [pets, setPets] = useState<ServerPet[] | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [error, setError] = useState("");
  const [target, setTarget] = useState<ServerPet | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [leaveError, setLeaveError] = useState("");
  const [listFailure, setListFailure] = useState<{ pet: ServerPet; removed: boolean } | null>(null);
  const active = useRef(false);
  const pending = useRef(false);
  const held = useRef<string | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const descriptionId = useId();

  useLayoutEffect(() => {
    active.current = true;
    return () => {
      active.current = false;
      if (held.current !== null) petRemovalHold.release(held.current);
      held.current = null;
    };
  }, []);

  useEffect(() => {
    let active = true;
    dependencies.accessiblePets.list().then(
      (result) => { if (active) setPets(result.filter((pet) => pet.accessRole === "FAMILY")); },
      (cause) => {
        if (!active) return;
        if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") expire();
        else setError(messageOf(cause));
      },
    );
    return () => { active = false; };
  }, [dependencies, expire, attempt]);

  useEffect(() => {
    if (target) dialog.current?.showModal();
  }, [target]);

  async function run(operation: (isCurrent: () => boolean) => Promise<void>) {
    const accountId = account?.id;
    const isCurrent = () => active.current && accountId !== undefined && isHttpSessionCurrent(accountId, sessionGeneration);
    if (pending.current || !isCurrent()) return;
    pending.current = true;
    setLeaving(true);
    try {
      await operation(isCurrent);
    } finally {
      pending.current = false;
      if (isCurrent()) setLeaving(false);
    }
  }

  async function recheckList(pet: ServerPet, removed: boolean, isCurrent: () => boolean) {
    const result = await reloadAfterFamilyLeave(selection, pet.id, isCurrent, async () => {
      try {
        return await dependencies.accessiblePets.list();
      } catch (cause) {
        if (isCurrent() && cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") expire();
        throw cause;
      }
    });
    if (!isCurrent()) return;
    if (result === null) {
      setListFailure({ pet, removed });
      return;
    }
    setListFailure(null);
    setPets(result.filter((item) => item.accessRole === "FAMILY"));
    if (removed) notify(`${pet.name}의 프로필을 내 목록에서 삭제했어요.`);
    if (result.length === 0) router.replace("/welcome");
    held.current = null;
    petRemovalHold.release(pet.id);
  }

  function finishLeave(pet: ServerPet, confirmed: boolean) {
    void run((isCurrent) => {
      if (confirmed) setLeaveError("");
      return leaveFamilyPet(confirmed, {
        isCurrent,
        leave: () => dependencies.family.leave(pet.id),
        closeDialog: () => dialog.current?.close(),
        expire,
        showError: setLeaveError,
        onAccessLost: async (removed) => {
          held.current = pet.id;
          petRemovalHold.hold(pet.id);
          selection.denyAccess(pet.id);
          dialog.current?.close();
          setTarget(null);
          setPets((previous) => previous?.filter(({ id }) => id !== pet.id) ?? null);
          await recheckList(pet, removed, isCurrent);
        },
      });
    });
  }

  if (error) return <div className="error" role="alert">{error}
    <button type="button" className="text-link" onClick={() => { setError(""); setPets(null); setAttempt((value) => value + 1); }}>다시 시도</button>
  </div>;
  if (pets === null) return <p className="visually-hidden" role="status">함께하는 가족을 확인하고 있어요…</p>;
  const visible = pets.filter((pet) => pet.mode === mode);
  return (<>
    {listFailure && <div className="error" role="alert">
      <p>{(listFailure.removed ? selectionUnconfirmed : lostListUnconfirmed).message}</p>
      <button type="button" className="text-link" disabled={leaving}
        onClick={() => void run((isCurrent) => recheckList(listFailure.pet, listFailure.removed, isCurrent))}>목록 다시 확인</button>
    </div>}
    {visible.length ? <div className={s.cards}>
      {visible.map((pet) => (
        <PetManagementCard key={pet.id} name={pet.name}
          photo={pet.profilePhoto?.thumbnailUrl}
          role="FAMILY"
          birth={pet.birthday?.replaceAll("-", ".") ?? (pet.birthYear ? `${pet.birthYear}년생` : "생일 미등록")}
          managementActions={
            <button type="button" className={`button secondary full ${s.manageButton} ${s.deleteButton}`}
              aria-label={`${pet.name} · 내 목록에서 삭제`} aria-haspopup="dialog" disabled={leaving || listFailure !== null} onClick={() => {
                setLeaveError("");
                setTarget(pet);
              }}>
              <Icon name="trash" size={16} />삭제
            </button>
          }>
          <ServerPetSelectButton petId={pet.id} indicateCurrent />
        </PetManagementCard>
      ))}
    </div> : showEmpty && <EmptyPetMode mode={mode} />}
      <dialog ref={dialog} className={`dialog ${s.familyRemovalDialog}`} aria-labelledby={titleId} aria-describedby={descriptionId}
        onClose={() => setTarget(null)} onCancel={(event) => { if (pending.current) event.preventDefault(); }}>
        <h2 id={titleId}>{target?.name}의 프로필을 <span>내 목록에서</span> 삭제할까요?</h2>
        <div id={descriptionId} className={s.familyRemovalCopy}>
          <p>
            <span>목록에서 삭제하면 가족에서 나가요.</span>{" "}
            <span>이 아이의 기록을 더 볼 수 없어요.</span>
          </p>
          <p>
            <span>내가 만든 초대 코드는 사라져요.</span>{" "}
            <span>다시 참여하려면 새 초대 코드가 필요해요.</span>
          </p>
        </div>
        {leaveError && <p className="error" role="alert">{leaveError}</p>}
        <div className="dialog-actions">
          <button type="button" className="button secondary" autoFocus disabled={leaving}
            onClick={() => { if (target) finishLeave(target, false); }}>취소</button>
          <button type="button" className="button destructive" disabled={leaving || !target}
            onClick={() => { if (target) finishLeave(target, true); }}>
            {leaving ? "삭제 중…" : "삭제하기"}
          </button>
        </div>
      </dialog>
  </>);
}
