"use client";

import { Icon } from "@/components/Icon";
import styles from "./PetManagementList.module.css";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useLayoutEffect, useRef, useState } from "react";

import { useApp } from "@/app/AppProvider";
import { useOptionalSelectedPetContext } from "../hooks/SelectedServerPet";
import type { ManagedPet } from "../types/ManagedPet";
import { createPetRemovalFlow, type PetRemovalError } from "../utils/petManagementRemoval";

export function PetManagementRemoval({ pet, href, onReload, disabled = false }: {
  pet: ManagedPet;
  href: string;
  onReload: () => void;
  disabled?: boolean;
}) {
  const app = useApp();
  const router = useRouter();
  const selection = useOptionalSelectedPetContext();
  const active = useRef(false);
  const [flow] = useState(createPetRemovalFlow);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<PetRemovalError>();
  const [previewError, setPreviewError] = useState("");

  useLayoutEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  const actions = {
    isCurrent: () => active.current && Boolean(app.account && app.isHttpSessionCurrent(app.account.id, app.sessionGeneration)),
    hasFamily: async () => (await app.dependencies.family.list(pet.id)).members.length > 0,
    confirm: (message: string) => window.confirm(message),
    deletePet: () => app.dependencies.petManagement.remove(pet.id),
    getManagedPet: () => app.dependencies.petManagement.get(pet.id),
    getAccessiblePet: () => app.dependencies.accessiblePets.get(pet.id),
    denyAccess: () => selection?.denyAccess(pet.id),
    onRemoved: () => {
      app.notify("내 관리 목록에서 제거했어요.");
      onReload();
      router.replace("/pets");
    },
    onReload,
    setBusy,
    setFailure,
    setPreviewError,
  };

  return <div>
    <button className={`button secondary full ${styles.manageButton} ${styles.deleteButton}`} aria-label={`${pet.name} 프로필 삭제`} type="button" disabled={disabled || busy || Boolean(failure)} onClick={() => void flow.remove(pet.name, actions)}>
      <Icon name="trash" size={16} />{busy ? "확인 중…" : "삭제"}
    </button>
    {previewError && <p className="error" role="alert">{previewError}</p>}
    {failure && <div className="error" role="alert">
      <p>{failure.message}</p>
      {failure.status === "login-required" &&
        <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>로그인</Link>}
      {failure.status === "missing" && <Link className="text-link" href="/pets">관리 목록 확인</Link>}
      {(failure.status === "conflict" || failure.status === "unconfirmed" || failure.status === "forbidden") &&
        <button type="button" className="text-link" disabled={busy} onClick={() => void flow.checkLatest(actions)}>최신 프로필 확인</button>}
    </div>}
  </div>;
}
