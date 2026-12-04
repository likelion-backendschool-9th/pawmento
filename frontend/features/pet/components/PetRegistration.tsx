"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useLayoutEffect, useRef, useState, type FormEvent } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import styles from "./PetProfileForm.module.css";
import { usePetKindInput } from "../hooks/usePetKindInput";
import type { PetKindDraft } from "../utils/petKindInput";
import { usePetProfilePhoto } from "../hooks/usePetProfilePhoto";
import { birthSelectionError } from "../utils/birthDateSelection";
import type { ManagedPet, RegisterPetInput } from "../types/ManagedPet";
import {
  createPetRegistrationSubmission,
  type RegistrationState,
} from "../utils/petRegistrationSubmission";
import { PetForm } from "./PetScreens";
import { PetIntroductionHeading } from "./PetIntroductionFields";
import { PetProfileFields } from "./PetProfileFields";
import { PetProfilePhotoPicker } from "./PetProfilePhotoPicker";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";

const initial: PetKindDraft<RegisterPetInput> = {
  name: "", species: null, birthday: "",
};

export function PetRegistration() {
  const { account, sessionReady, sessionSource } = useApp();

  if (!sessionReady) return null;
  if (account && sessionSource === "demo") return <PetForm key={account.id} />;
  if (!account || sessionSource !== "http") {
    return (
      <p className="error" role="alert">
        반려동물을 등록하려면 로그인해 주세요. <Link href="/sign-in?returnTo=/pets/new">로그인</Link>
      </p>
    );
  }

  return <ServerRegistration key={account.id} accountId={account.id} />;
}

function ServerRegistration({ accountId }: { accountId: string }) {
  const { dependencies, notify } = useApp();
  const { confirmForHome } = useSelectedPetContext();
  const router = useRouter();
  // 등록은 끝났지만 새 아이의 접근 확인이나 선택 연결을 하지 못했다. 등록을 다시 보내지 않고 연결만 다시 시도한다(#626-S4)
  const [connectFailed, setConnectFailed] = useState<ManagedPet | null>(null);
  const photo = usePetProfilePhoto();
  const active = useRef(false);
  const photoPending = useRef(false);
  const connectionStarted = useRef(false);
  const leaving = useRef(false);
  const [registered, setRegistered] = useState<ManagedPet | null>(null);
  const [photoBusy, setPhotoBusy] = useState(false);
  const [connectionAttempted, setConnectionAttempted] = useState(false);
  const [photoError, setPhotoError] = useState("");
  const submission = useRef<ReturnType<typeof createPetRegistrationSubmission> | null>(null);
  const [input, setInput] = useState(initial);
  const { field: kindField, pending: kindPending, confirmedInput } = usePetKindInput(input, setInput);
  const birthdayError = birthSelectionError(input.birthday);
  const [state, setState] = useState<RegistrationState>({ status: "idle" });
  const error = "message" in state ? state.message : undefined;
  const photoDisabled = photoBusy || state.status === "saving" || state.status === "unconfirmed" || state.status === "login-required";

  useLayoutEffect(() => {
    active.current = true;
    submission.current = createPetRegistrationSubmission(
      () => active.current ? { source: "http", accountId } : null,
    );
    return () => {
      active.current = false;
      submission.current = null;
    };
  }, [accountId]);

  useUnsavedChanges(
    state.status !== "saved" && (kindPending || Boolean(photo.selection) || JSON.stringify(input) !== JSON.stringify(initial)),
  );

  function finish(pet: ManagedPet) {
    leaving.current = true;
    notify(`${pet.name} 프로필을 등록했어요. 태그 ${pet.tag}`);
    void connect(pet);
  }

  // 서버에서 새 아이의 접근을 다시 확인하고 계정 선택으로 저장한 뒤 그 아이의 홈으로 간다(#626-S4)
  async function connect(pet: ManagedPet) {
    setConnectFailed(null);
    const confirmed = await confirmForHome(pet.id);
    if (!active.current) return;
    if (confirmed) router.replace(`/home?petId=${encodeURIComponent(pet.id)}`);
    else setConnectFailed(pet);
  }

  async function submitPhoto(pet: ManagedPet, file: File) {
    if (photoPending.current || leaving.current || !active.current) return;
    photoPending.current = true;
    setPhotoBusy(true);
    setPhotoError("");
    try {
      const saved = await photo.save(pet.id, file, () => {
        connectionStarted.current = true;
        setConnectionAttempted(true);
      });
      if (saved && active.current) finish(pet);
    } catch (cause) {
      if (active.current) {
        setPhotoError(cause instanceof Error ? cause.message : "사진을 저장하지 못했어요.");
      }
    } finally {
      photoPending.current = false;
      if (active.current && !leaving.current) setPhotoBusy(false);
    }
  }

  function selectPhoto(file: File | null) {
    photo.select(file);
    setPhotoError("");
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (birthdayError || photo.selectionError) return;
    if (registered) {
      if (photo.selection) void submitPhoto(registered, photo.selection.file);
      return;
    }

    if (!confirmedInput) return;
    void submission.current?.(confirmedInput, dependencies.petManagement.register, setState, (pet) => {
      if (!photo.selection) {
        finish(pet);
        return;
      }
      setRegistered(pet);
      void submitPhoto(pet, photo.selection.file);
    });
  }

  return (
    <div className={styles.page}>
      <Link href="/pets" className="text-link">← 함께하는 친구들</Link>
      <PetIntroductionHeading variant="create" />
      <form onSubmit={save} className={styles.form}>
        <section className={styles.fields}>
          <PetProfileFields
            input={input}
            change={(key, value) => setInput((previous) => ({ ...previous, [key]: value }))}
            kindField={kindField}
            disabled={state.status !== "idle"}
            birthdayError={birthdayError}
            photoDisabled={photoDisabled}
            photo={<PetProfilePhotoPicker
              preview={photo.selection?.preview}
              alt="선택한 프로필 사진"
              disabled={photoDisabled}
              onSelect={selectPhoto}
              onClear={photo.selection || photo.selectionError ? () => selectPhoto(null) : undefined}
            />}
          />
          {registered && (
            <p role="status">
              {photoBusy ? "반려동물을 등록했어요. 사진을 확인하고 있어요…" : "반려동물을 등록했어요."}
            </p>
          )}
          {connectFailed && (
            <p className="error" role="alert">
              {connectFailed.name} 프로필은 등록했어요. 아이의 공간을 확인하지 못했어요.
              <button type="button" className="text-link" onClick={() => void connect(connectFailed)}>다시 확인</button>
            </p>
          )}
          {(photo.selectionError || photoError) && (
            <p className="error" role="alert">{photo.selectionError || photoError}</p>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
              {state.status === "unconfirmed" && <Link className="text-link" href="/pets">목록 확인</Link>}
              {state.status === "login-required" && <Link className="text-link" href="/sign-in?returnTo=/pets/new">로그인</Link>}
            </p>
          )}
          <button className="button primary full" disabled={registered ? photoBusy || !photo.selection : state.status !== "idle" || !confirmedInput || Boolean(birthdayError || photo.selectionError)}>
            {registered
              ? photoBusy ? "사진 처리 중…" : "사진 다시 저장하기"
              : state.status === "saving" ? "저장하는 중…" : "반려동물 등록"}
            <Icon name="arrow" size={17} />
          </button>
          {registered && (
            <button
              type="button"
              className="text-link"
              disabled={photoBusy && connectionAttempted}
              onClick={() => {
                // PUT 이후에는 응답을 취소해도 서버에 저장된 사진이 남을 수 있다.
                if (leaving.current || (photoPending.current && connectionStarted.current)) return;
                photo.cancel();
                finish(registered);
              }}
            >
              {connectionAttempted ? "목록에서 등록 상태 확인" : "사진 없이 목록으로"}
            </button>
          )}
        </section>
      </form>
    </div>
  );
}
