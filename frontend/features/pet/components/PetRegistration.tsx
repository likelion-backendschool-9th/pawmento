"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useLayoutEffect, useRef, useState, type FormEvent } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import styles from "./PetProfileForm.module.css";
import type { RegisterPetInput } from "../types/ManagedPet";
import {
  createPetRegistrationSubmission,
  type RegistrationState,
} from "../utils/petRegistrationSubmission";
import { PetForm } from "./PetScreens";
import { PetProfileFields } from "./PetProfileFields";
import { PetIntroductionHeading } from "./PetIntroductionFields";

const initial: RegisterPetInput = { name: "", species: "DOG", breed: "", birthday: "" };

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
  const router = useRouter();
  const submission = useRef<ReturnType<typeof createPetRegistrationSubmission> | null>(null);
  const [input, setInput] = useState(initial);
  const [partialBirthDate, setPartialBirthDate] = useState(false);
  const [state, setState] = useState<RegistrationState>({ status: "idle" });
  const error = "message" in state ? state.message : undefined;

  useLayoutEffect(() => {
    let mounted = true;
    submission.current = createPetRegistrationSubmission(
      () => mounted ? { source: "http", accountId } : null,
    );
    return () => {
      mounted = false;
      submission.current = null;
    };
  }, [accountId]);

  useUnsavedChanges(
    state.status !== "saved" && (partialBirthDate || JSON.stringify(input) !== JSON.stringify(initial)),
  );

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (partialBirthDate) return;
    void submission.current?.(input, dependencies.petManagement.register, setState, (pet) => {
      notify(`${pet.name} 프로필을 등록했어요. 태그 ${pet.tag}`);
      router.replace("/pets");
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
            photo={<div className={styles.photoPlaceholder} role="img" aria-label="프로필 사진 자리"><Icon name="camera" size={30} /><span>프로필 사진</span></div>}
            disabled={state.status !== "idle"}
            onPreviewChange={setPartialBirthDate}
          />
          {error && (
            <p className="error" role="alert">
              {error}
              {state.status === "unconfirmed" && <Link className="text-link" href="/pets">목록 확인</Link>}
              {state.status === "login-required" && <Link className="text-link" href="/sign-in?returnTo=/pets/new">로그인</Link>}
            </p>
          )}
          <button className="button primary full" disabled={state.status !== "idle" || partialBirthDate}>
            {state.status === "saving" ? "저장하는 중…" : "반려동물 등록"}
            <Icon name="arrow" size={17} />
          </button>
        </section>
      </form>
    </div>
  );
}
