"use client";

import Link from "next/link";
import { useLayoutEffect, useRef, useState, type FormEvent } from "react";
import { Icon } from "@/components/Icon";
import { ApplicationError } from "@/lib/application/ApplicationError";
import styles from "./PetProfileForm.module.css";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import { messageOf } from "../../shell/utils/presentation";
import { serverPetSpeciesName } from "../types/petSpecies";
import type { createPetManagementApi } from "../api/petManagementApi";
import { usePetProfilePhoto } from "../hooks/usePetProfilePhoto";
import { birthSelectionError } from "../utils/birthDateSelection";
import { managedPetBirthInfo } from "../utils/managedPetBirthInfo";
import type { ManagedPet } from "../types/ManagedPet";
import { profileChanges, profileInput, rebaseProfileInput } from "../utils/petManagementEdit";
import { PetIntroductionHeading } from "./PetIntroductionFields";
import { PetProfileFields } from "./PetProfileFields";
import { PetProfilePhotoPicker } from "./PetProfilePhotoPicker";

export function PetManagementEditor({ pet, api, href, onCancel, onSaved }: {
  pet: ManagedPet;
  api: Pick<ReturnType<typeof createPetManagementApi>, "edit" | "get">;
  href: string;
  onCancel: () => void;
  onSaved: () => void;
}) {
  const [original, setOriginal] = useState(() => profileInput(pet));
  const [input, setInput] = useState(() => profileInput(pet));
  const [kindPending, setKindPending] = useState(false);
  const [busy, setBusy] = useState(false);
  const birthdayError = input.birthday === original.birthday ? undefined : birthSelectionError(input.birthday);
  const [error, setError] = useState("");
  const [blocked, setBlocked] = useState(false);
  const [loginRequired, setLoginRequired] = useState(false);
  const [conflict, setConflict] = useState(false);
  const [latest, setLatest] = useState<ManagedPet | null>(null);
  const photo = usePetProfilePhoto();
  const [photoUrl, setPhotoUrl] = useState(pet.profilePhotoUrl);
  const [removePhoto, setRemovePhoto] = useState(false);
  const [photoBusy, setPhotoBusy] = useState(false);
  const savedProfile = useRef(false);
  const active = useRef(false);
  const pending = useRef(false);
  const dirty = kindPending || Boolean(photo.selection) || removePhoto || JSON.stringify(input) !== JSON.stringify(original);
  useUnsavedChanges(dirty);

  useLayoutEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  function showError(cause: unknown) {
    const code = cause instanceof ApplicationError ? cause.code : undefined;
    const unauthorized = code === "UNAUTHORIZED";
    const forbidden = code === "FORBIDDEN";
    const missing = code === "NOT_FOUND";
    setLoginRequired(unauthorized);
    setBlocked(unauthorized || forbidden || missing);
    if (code === "CONFLICT") setConflict(true);
    setError(
      unauthorized ? "프로필을 수정하려면 로그인해 주세요." :
      forbidden ? "이 반려동물의 프로필을 수정할 권한이 없어요." :
      missing ? "반려동물을 찾을 수 없어요." :
      code === "CONFLICT" ? "저장 중 충돌이 발생했어요. 최신 프로필을 확인해 주세요." :
      messageOf(cause),
    );
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending.current || blocked || conflict || birthdayError || photo.selectionError || kindPending || !dirty) return;
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      const changes = profileChanges(original, input);
      if (Object.keys(changes).length) {
        await api.edit(pet.id, changes);
        if (!active.current) return;
        savedProfile.current = true;
        const saved = { ...original, ...changes };
        if (changes.species && changes.species !== "CUSTOM") delete saved.customSpeciesName;
        setOriginal(saved);
        setInput(saved);
      }
      if (!active.current) return;
      if (photo.selection || removePhoto) {
        setPhotoBusy(true);
        const saved = photo.selection
          ? await photo.save(pet.id, photo.selection.file)
          : await photo.remove(pet.id);
        if (!saved) return;
      }
      if (active.current) onSaved();
    } catch (cause) {
      if (active.current) showError(cause);
    } finally {
      pending.current = false;
      if (active.current) {
        setBusy(false);
        setPhotoBusy(false);
      }
    }
  }

  async function checkLatest() {
    if (pending.current || blocked) return;
    pending.current = true;
    setBusy(true);
    try {
      const result = await api.get(pet.id);
      if (active.current) {
        setLatest(result);
        setError("");
      }
    } catch (cause) {
      if (active.current) showError(cause);
    } finally {
      pending.current = false;
      if (active.current) setBusy(false);
    }
  }

  return (
    <div className={styles.page}>
      <PetIntroductionHeading variant="edit" />
      <form onSubmit={save} className={styles.form}>
        <section className={styles.fields}>
          <PetProfileFields
            key={JSON.stringify(original)}
            input={input}
            change={(key, value) => setInput((previous) => ({ ...previous, [key]: value }))}
            onKindChange={({ species, customSpeciesName }) => setInput((previous) => ({ ...previous, species, customSpeciesName }))}
            onKindPendingChange={setKindPending}
            birthdayCanBeEmpty={!original.birthday}
            birthdayError={birthdayError}
            disabled={busy || blocked}
            photo={<PetProfilePhotoPicker
              preview={photo.selection?.preview ?? (removePhoto ? undefined : photoUrl ?? undefined)}
              alt={`${pet.name} 프로필`}
              useDefaultPhoto
              disabled={busy || blocked}
              onSelect={(file) => {
                setRemovePhoto(false);
                photo.select(file);
              }}
              onClear={photo.selection || photo.selectionError || photoUrl ? () => {
                if (photo.selection || photo.selectionError) photo.select(null);
                else setRemovePhoto(!removePhoto);
              } : undefined}
              clearLabel={photo.selection || photo.selectionError ? "사진 선택 취소" : removePhoto ? "사진 제거 취소" : "사진 제거"}
            />}
          />
          {photo.selectionError && <p className="error" role="alert">{photo.selectionError}</p>}
          {photoBusy && <p role="status">사진을 처리하고 있어요…</p>}
          {error && (
            <p className="error" role="alert">
              {error}{" "}
              {loginRequired && (
                <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>
                  로그인
                </Link>
              )}
            </p>
          )}
          {conflict && !blocked && (
            <button type="button" className="text-link" disabled={busy} onClick={checkLatest}>
              최신 프로필 확인
            </button>
          )}
          {latest && (
            <div>
              <p role="status">
                서버 프로필 · {latest.name} · {serverPetSpeciesName(latest)} · {latest.breed || "품종 미입력"} ·{" "}
                {latest.birthday || latest.birthYear !== null
                  ? managedPetBirthInfo(latest).value
                  : "출생 정보 미입력"}
              </p>
              <button
                type="button"
                className="text-link"
                disabled={busy || blocked}
                onClick={() => {
                  const current = profileInput(latest);
                  setInput(rebaseProfileInput(original, input, current));
                  setOriginal(current);
                  setKindPending(false);
                  setPhotoUrl(latest.profilePhotoUrl);
                  if (!latest.profilePhotoUrl) setRemovePhoto(false);
                  setLatest(null);
                  setConflict(false);
                }}
              >
                최신 값 기준으로 계속 편집
              </button>
            </div>
          )}
          <button className="button primary full" disabled={busy || blocked || conflict || !dirty || kindPending || Boolean(birthdayError || photo.selectionError)}>
            {busy ? "저장하는 중…" : "프로필 저장하기"}
            <Icon name="arrow" size={17} />
          </button>
          <button
            type="button"
            className="text-link"
            disabled={busy && !photoBusy}
            onClick={() => {
              if (dirty && !window.confirm("저장하지 않은 변경 사항을 버릴까요?")) return;
              photo.cancel();
              if (savedProfile.current) onSaved();
              else onCancel();
            }}
          >
            취소
          </button>
        </section>
      </form>
    </div>
  );
}
