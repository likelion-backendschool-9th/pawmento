"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useLayoutEffect, useRef, useState } from "react";

import { useApp } from "@/app/AppProvider";
import { ApplicationError } from "../../../lib/application/ApplicationError";
import { messageOf } from "../../shell/utils/presentation";
import { useOptionalSelectedPetContext } from "../hooks/SelectedServerPet";
import type { ManagedPet } from "../types/ManagedPet";
import { petRemovalError } from "../utils/petManagementRemoval";

export function PetManagementRemoval({ pet, href, onReload }: {
  pet: ManagedPet;
  href: string;
  onReload: () => void;
}) {
  const app = useApp();
  const router = useRouter();
  const selection = useOptionalSelectedPetContext();
  const active = useRef(false);
  const pending = useRef(false);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<ReturnType<typeof petRemovalError>>();
  const [previewError, setPreviewError] = useState("");

  useLayoutEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  function current() {
    return active.current && Boolean(app.account && app.isHttpSessionCurrent(app.account.id, app.sessionGeneration));
  }

  async function run(operation: () => Promise<void>) {
    if (pending.current || !current()) return;
    pending.current = true;
    setBusy(true);
    try {
      await operation();
    } finally {
      pending.current = false;
      if (current()) setBusy(false);
    }
  }

  function remove() {
    void run(async () => {
      setPreviewError("");
      setFailure(undefined);
      let hasFamily: boolean;
      try {
        hasFamily = (await app.dependencies.family.list(pet.id)).members.length > 0;
      } catch (cause) {
        if (current()) setPreviewError(messageOf(cause));
        return;
      }
      if (!current()) return;
      const familyStatus = hasFamily ? "현재 함께하는 가족이 있어요." : "현재 함께하는 가족이 없어요.";
      const consequence = "가족이 있으면 가장 먼저 가입한 가족이 소유권을 이어받고 기록은 그대로 남아요. "
        + "가족이 없으면 기록이 없는 경우에만 프로필이 삭제돼요.";
      if (!window.confirm(`${pet.name} 프로필을 내 관리 목록에서 제거할까요?\n\n${familyStatus} ${consequence}`) || !current()) return;
      try {
        await app.dependencies.petManagement.remove(pet.id);
        if (!current()) return;
        selection?.denyAccess(pet.id);
        app.notify("내 관리 목록에서 제거했어요.");
        router.replace("/pets");
      } catch (cause) {
        if (!current()) return;
        const error = petRemovalError(cause);
        if (error.status === "missing") selection?.denyAccess(pet.id);
        setFailure(error);
      }
    });
  }

  function checkLatest() {
    void run(async () => {
      try {
        await app.dependencies.petManagement.get(pet.id);
        if (current()) onReload();
      } catch (cause) {
        if (!current()) return;
        const error = petRemovalError(cause);
        if (error.status === "missing") selection?.denyAccess(pet.id);
        if (error.status === "forbidden") {
          try {
            await app.dependencies.accessiblePets.get(pet.id);
          } catch (readError) {
            if (current() && readError instanceof ApplicationError &&
                (readError.code === "NOT_FOUND" || readError.code === "FORBIDDEN")) {
              selection?.denyAccess(pet.id);
            }
          }
        }
        if (current()) setFailure(error);
      }
    });
  }

  return <div>
    <button className="text-link danger" type="button" disabled={busy || Boolean(failure)} onClick={remove}>
      {busy ? "프로필을 확인하고 있어요…" : "관리 목록에서 프로필 제거"}
    </button>
    {previewError && <p className="error" role="alert">{previewError}</p>}
    {failure && <div className="error" role="alert">
      <p>{failure.message}</p>
      {failure.status === "login-required" &&
        <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>로그인</Link>}
      {failure.status === "missing" && <Link className="text-link" href="/pets">관리 목록 확인</Link>}
      {(failure.status === "conflict" || failure.status === "unconfirmed" || failure.status === "forbidden") &&
        <button type="button" className="text-link" disabled={busy} onClick={checkLatest}>최신 프로필 확인</button>}
    </div>}
  </div>;
}
