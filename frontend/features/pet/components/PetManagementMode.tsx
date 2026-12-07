"use client";

import { PetManagementBackLink } from "./PetManagementBackLink";
import Link from "next/link";
import { useLayoutEffect, useRef, useState } from "react";
import type { ManagedPet } from "../types/ManagedPet";
import { createModeSubmission } from "../utils/petManagementMode";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { PetModeForm } from "./ModeScreen";

export function PetManagementMode({
  pet,
  changeMode,
  href,
  backLabel,
  onBack,
  onSaved,
  onReload,
}: {
  pet: ManagedPet;
  changeMode: (petId: string, mode: ManagedPet["mode"]) => Promise<void>;
  href: string;
  /** 복귀 버튼은 하나다. 목록 진입은 ‘함께하는 친구들’, 프로필·직접 진입은 ‘프로필로 돌아가기’ (#856) */
  backLabel: string;
  onBack: () => void;
  onSaved: () => void;
  onReload: () => void;
}) {
  const selection = useSelectedPetContext();
  const [mode, setMode] = useState(pet.mode);
  const [status, setStatus] = useState<"idle" | "saving" | "refresh-error" | "error" | "login-required">("idle");
  const [error, setError] = useState("");
  const submission = useRef<ReturnType<typeof createModeSubmission> | null>(null);
  const busy = status === "saving";

  // The parent unmounts this screen on account, session source or pet change.
  useLayoutEffect(() => {
    let active = true;
    submission.current = createModeSubmission(() => active, changeMode);
    return () => {
      active = false;
      submission.current = null;
    };
  }, [changeMode]);

  async function refreshAfterSave() {
    const current = submission.current;
    setStatus("saving");
    const refreshed = await selection.refreshIfCurrent(pet.id);
    if (current !== submission.current || refreshed === "inactive") return;
    if (refreshed === "done") onSaved();
    else setStatus("refresh-error");
  }

  async function save() {
    if (status !== "idle" || mode === pet.mode || !submission.current) return;
    setStatus("saving");
    const result = await submission.current(pet, mode);
    if (!result) return;
    if (result.status === "saved") {
      await refreshAfterSave();
      return;
    }
    if (result.status === "error") setError(result.message);
    setStatus(result.status);
  }

  return (
    <>
      {/* 저장 중에 화면을 닫으면 저장 뒤 현재 선택 재조회가 빠지므로 저장 중에는 막는다 */}
      <PetManagementBackLink disabled={busy} onClick={onBack}>{backLabel}</PetManagementBackLink>
      <PetModeForm
        pet={pet}
        mode={mode}
        onSelect={setMode}
        busy={busy}
        blocked={status !== "idle" && !busy}
        onSave={save}
        server
        feedback={
          status === "login-required" ? (
            <p className="error" role="alert">
              모드를 변경하려면 로그인해 주세요.{" "}
              <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>로그인</Link>
            </p>
          ) : status === "refresh-error" ? (
            <p className="error" role="alert">
              모드는 저장했지만 현재 선택 정보를 불러오지 못했어요.{" "}
              <button type="button" className="text-link" onClick={() => void refreshAfterSave()}>다시 조회</button>
            </p>
          ) : status === "error" ? (
            <p className="error" role="alert">
              {error}{" "}
              <button type="button" className="text-link" onClick={onReload}>프로필 다시 조회</button>
            </p>
          ) : null
        }
      />
    </>
  );
}
