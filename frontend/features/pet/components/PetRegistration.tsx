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
  registerPetWithPreparedPhoto,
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
  const { completeSetup, retrySetupSave } = useSelectedPetContext();
  const router = useRouter();
  // 등록은 끝났지만 새 아이의 접근 확인이나 선택 저장을 하지 못했다. 등록을 다시 보내지 않고 연결만 다시 시도한다(#626-S4)
  const [connectFailed, setConnectFailed] = useState<{ pet: ManagedPet; step: "unconfirmed" | "unsaved" } | null>(null);
  const photo = usePetProfilePhoto();
  const active = useRef(false);
  const readyAssetId = useRef<number | undefined>(undefined);
  const [photoError, setPhotoError] = useState("");
  const submission = useRef<ReturnType<typeof createPetRegistrationSubmission> | null>(null);
  const [input, setInput] = useState(initial);
  const { field: kindField, pending: kindPending, confirmedInput } = usePetKindInput(input, setInput);
  const birthdayError = birthSelectionError(input.birthday);
  const [state, setState] = useState<RegistrationState>({ status: "idle" });
  const error = "message" in state ? state.message : undefined;
  const photoDisabled = state.status !== "idle";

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
    notify(`${pet.name} 프로필을 등록했어요. 태그 ${pet.tag}`);
    void connect(pet);
  }

  // 서버에서 새 아이의 접근을 다시 확인하고, 계정 선택 저장이 성공한 뒤에 그 아이의 홈으로 간다(#626-S4)
  // 저장만 실패했으면 접근 확인은 다시 하지 않고 저장만 다시 시도한다(#694 리뷰)
  async function connect(pet: ManagedPet, saveOnly = false) {
    setConnectFailed(null);
    const result = saveOnly ? await retrySetupSave(pet.id) : await completeSetup(pet.id);
    if (!active.current) return;
    if (result === "saved") router.replace(`/home?petId=${encodeURIComponent(pet.id)}`);
    else setConnectFailed({ pet, step: result });
  }

  function selectPhoto(file: File | null) {
    readyAssetId.current = undefined;
    photo.select(file);
    setPhotoError("");
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (birthdayError || photo.selectionError || !confirmedInput) return;
    const file = photo.selection?.file;
    if (!file) {
      setPhotoError("반려동물 프로필 사진을 선택해 주세요.");
      return;
    }

    void submission.current?.(confirmedInput, (draft) => registerPetWithPreparedPhoto(
      readyAssetId,
      () => photo.prepareRegistration(file),
      (assetId) => dependencies.petManagement.register(draft, assetId),
    ), setState, finish);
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
          {!photo.selection && !photoError && <p>반려동물 프로필 사진은 필수예요.</p>}
          {connectFailed && (
            <p className="error" role="alert">
              {connectFailed.step === "unsaved"
                ? `${connectFailed.pet.name} 프로필은 등록했어요. 다음에 이어볼 아이로 저장하지 못했어요.`
                : `${connectFailed.pet.name} 프로필은 등록했어요. 아이의 공간을 확인하지 못했어요.`}
              <button type="button" className="text-link" onClick={() => void connect(connectFailed.pet, connectFailed.step === "unsaved")}>
                {connectFailed.step === "unsaved" ? "다시 저장" : "다시 확인"}
              </button>
            </p>
          )}
          {(photo.selectionError || photoError) && (
            <p className="error" role="alert">{photo.selectionError || photoError}</p>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
              {state.status === "unconfirmed" && <Link className="text-link" href="/pets">관리 목록 확인</Link>}
              {state.status === "login-required" && <Link className="text-link" href="/sign-in?returnTo=/pets/new">로그인</Link>}
            </p>
          )}
          <button
            className="button primary full"
            disabled={state.status === "saving" || state.status === "saved" || state.status === "login-required" ||
              !confirmedInput || Boolean(birthdayError || photo.selectionError)}
          >
            {state.status === "saving" ? "사진을 확인하고 등록하는 중…" :
              state.status === "unconfirmed" ? "등록 다시 확인하기" : "반려동물 등록"}
            <Icon name="arrow" size={17} />
          </button>
        </section>
      </form>
    </div>
  );
}
