"use client";

import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetSelectButton } from "../../pet/components/ServerPetSelectButton";
import { useEffect, useId, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { EmptyPetMode } from "../../pet/components/PetManagementTabs";
import { PetManagementCard } from "../../pet/components/PetManagementCard";
import s from "../../pet/components/PetManagementList.module.css";
import { messageOf } from "../../shell/utils/presentation";
import type { ServerPet } from "../../pet/types/ServerPet";
import { ApplicationError } from "@/lib/application/ApplicationError";

export function MyFamilyPets({ mode, showEmpty = false }: { mode: ServerPet["mode"]; showEmpty?: boolean }) {
  const { account, dependencies, isHttpSessionCurrent, notify, sessionGeneration } = useApp();
  const selection = useSelectedPetContext();
  const { expire } = selection;
  const [pets, setPets] = useState<ServerPet[] | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [error, setError] = useState("");
  const [target, setTarget] = useState<ServerPet | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [leaveError, setLeaveError] = useState("");
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const descriptionId = useId();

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

  async function leave(pet: ServerPet) {
    if (leaving || !account || !isHttpSessionCurrent(account.id, sessionGeneration)) return;
    const isCurrent = () => dialog.current && isHttpSessionCurrent(account.id, sessionGeneration);
    setLeaving(true);
    setLeaveError("");
    try {
      await dependencies.family.leave(pet.id);
    } catch (cause) {
      if (isCurrent()) {
        if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") expire();
        else setLeaveError(messageOf(cause));
        setLeaving(false);
      }
      return;
    }
    if (!isCurrent()) return;

    dialog.current?.close();
    setTarget(null);
    setLeaving(false);
    setPets((previous) => previous?.filter(({ id }) => id !== pet.id) ?? null);
    notify(`${pet.name}의 프로필을 내 목록에서 삭제했어요.`);

    const current = selection.getSnapshot();
    selection.denyAccess(pet.id);
    if (current.requestedId === pet.id || current.status === "unselected") {
      void selection.reenter();
    }
  }

  if (error) return <div className="error" role="alert">{error}
    <button type="button" className="text-link" onClick={() => { setError(""); setPets(null); setAttempt((value) => value + 1); }}>다시 시도</button>
  </div>;
  if (pets === null) return <p className="loading-bar" role="status">함께하는 가족을 확인하고 있어요…</p>;
  const visible = pets.filter((pet) => pet.mode === mode);
  if (!visible.length) return showEmpty ? <EmptyPetMode mode={mode} /> : null;
  return (
    <div className={s.cards}>
      {visible.map((pet) => (
        <PetManagementCard key={pet.id} name={pet.name}
          photo={pet.profilePhoto?.thumbnailUrl}
          role="FAMILY"
          birth={pet.birthday?.replaceAll("-", ".") ?? (pet.birthYear ? `${pet.birthYear}년생` : "생일 미등록")}
          managementActions={
            <button type="button" className={`button secondary full ${s.manageButton} ${s.deleteButton}`}
              aria-label={`${pet.name} · 내 목록에서 삭제`} aria-haspopup="dialog" onClick={() => {
                setLeaveError("");
                setTarget(pet);
              }}>
              <Icon name="trash" size={16} />삭제
            </button>
          }>
          <ServerPetSelectButton petId={pet.id} indicateCurrent />
        </PetManagementCard>
      ))}
      <dialog ref={dialog} className={`dialog ${s.familyRemovalDialog}`} aria-labelledby={titleId} aria-describedby={descriptionId}
        onClose={() => setTarget(null)} onCancel={(event) => { if (leaving) event.preventDefault(); }}>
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
            onClick={() => dialog.current?.close()}>취소</button>
          <button type="button" className="button destructive" disabled={leaving || !target}
            onClick={() => { if (target) void leave(target); }}>
            {leaving ? "삭제 중…" : "삭제하기"}
          </button>
        </div>
      </dialog>
    </div>
  );
}
