"use client";
import { PetManagementCard, PetManagementHeading } from "./PetManagementCard";
import { PetManagementTabs, EmptyPetMode } from "./PetManagementTabs";
import listStyles from "./PetManagementList.module.css";
import { birthSelectionLabel } from "../utils/birthDateSelection";
import { initialPetManagementTab } from "../utils/petManagementMode";

import { PetManagementBackLink } from "./PetManagementBackLink";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useConfirmNavigation } from "@/components/UnsavedChangesProvider";
import { Icon } from "@/components/Icon";
import { PhotoPicker } from "@/components/PhotoPicker";
import { today } from "@/lib/date";
import { isCalendarDate } from "@/lib/calendar";
import type { Pet } from "../types/Pet";
import { usePetKindInput } from "../hooks/usePetKindInput";
import type { PetKindDraft } from "../utils/petKindInput";
import type { PetInput } from "../types/Pet";
import { EmptyState } from "../../shell/components/WorkspaceUi";
import { PetProfileFields } from "./PetProfileFields";
import { PetIntroductionHeading } from "./PetIntroductionFields";
import profileStyles from "./PetProfileForm.module.css";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import { messageOf } from "../../shell/utils/presentation";

/** Switches only among pets of this browser's workspace; server IDs never enter it. */
function useSelectWorkspacePet() {
  const app = useApp();
  const router = useRouter();
  const confirmNavigation = useConfirmNavigation();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function select(pet: Pet) {
    if (pet.id === app.state.selectedPetId || !confirmNavigation()) return;
    setBusy(true);
    setError("");
    try {
      await app.dependencies.workspace.selectPet(app.account!.id, pet.id);
      await app.refresh();
      router.push("/home");
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, select };
}

export function PetList() {
  const app = useApp();
  const { busy, error, select } = useSelectWorkspacePet();
  const [chosenMode, setMode] = useState<Pet["mode"] | null>(null);
  const mode = chosenMode ?? initialPetManagementTab(
    app.state.pets.find((pet) => pet.id === app.state.selectedPetId)?.mode,
    app.state.pets.map((pet) => pet.mode),
  );
  const visible = app.state.pets.filter((pet) => pet.mode === mode);
  return (
    <>
      <PetManagementHeading />
      <PetManagementTabs value={mode} onChange={setMode}>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {app.state.pets.length ? (
        visible.length ? <div className={listStyles.cards}>
          {visible.map((pet) => {
            const owner = !pet.accessRole || pet.accessRole === "OWNER";
            const familyHref = `/pets/${pet.id}/family`;
            return <PetManagementCard key={pet.id} name={pet.name} photo={pet.photoUrl}
              mode={pet.mode} role={owner ? "OWNER" : "FAMILY"}
              birth={pet.birthday ? pet.birthday.replaceAll("-", ".") : pet.birthDatePreview ? birthSelectionLabel(pet.birthDatePreview) : "생일 미등록"}
              profileHref={owner ? `/pets/${pet.id}` : familyHref}
              managementActions={owner && <>
                <Link className={`button secondary full ${listStyles.manageButton}`} href={`/pets/${pet.id}/settings/mode`} aria-label={`${pet.name} 모드 변경`}><Icon name="settings" size={16} />모드 변경</Link>
                <DemoPetRemoval pet={pet} />
              </>}>
              <button className="button secondary full" disabled={busy || app.state.selectedPetId === pet.id}
                aria-pressed={app.state.selectedPetId === pet.id}
                aria-label={`${pet.name}${app.state.selectedPetId === pet.id ? " · 현재 기록 중인 아이" : "와 기록하기"}`}
                onClick={() => void select(pet)}>
                {app.state.selectedPetId === pet.id ? "현재 기록 중인 아이" : "이 아이와 기록하기"}
                <Icon name="arrow" size={17} />
              </button>
            </PetManagementCard>;
          })}
        </div> : <EmptyPetMode mode={mode} />
      ) : (
        <EmptyState
          title="첫 친구를 소개해 주세요"
          body="함께하는 친구만의 기록 공간을 만들어드릴게요."
          href="/pets/new"
          action="등록하기"
        />
      )}
      </PetManagementTabs>
    </>
  );
}

function DemoPetRemoval({ pet }: { pet: Pet }) {
  const app = useApp();
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  return <div>
    <button type="button" className={`button secondary full ${listStyles.manageButton} ${listStyles.deleteButton}`}
      aria-label={`${pet.name} 프로필 삭제`} disabled={busy} onClick={async () => {
        if (!window.confirm("이 친구의 프로필을 삭제할까요? 기록이 있으면 프로필을 유지합니다.")) return;
        setBusy(true); setError("");
        try {
          await app.dependencies.workspace.deletePet(app.account!.id, pet.id);
          await app.refresh();
          app.notify("프로필을 삭제했어요.");
          router.replace("/pets");
        } catch (cause) { setError(messageOf(cause)); }
        finally { setBusy(false); }
      }}><Icon name="trash" size={16} />{busy ? "확인 중…" : "삭제"}</button>
    {error && <p className="error" role="alert">{error}</p>}
  </div>;
}

export function PetForm({ pet }: { pet?: Pet }) {
  const app = useApp();
  const router = useRouter();
  const initial: PetKindDraft<PetInput> = {
    name: pet?.name ?? "",
    species: pet?.species ?? null,
    customSpeciesName: pet?.customSpeciesName,
    speciesDetail: pet?.speciesDetail,
    birthday: pet?.birthday ?? "",
    birthDatePreview: pet?.birthDatePreview,
    photoUrl: pet?.photoUrl ?? "",
  };
  const [input, setInput] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);
  const { field: kindField, pending: kindPending, confirmedInput } = usePetKindInput(input, setInput, () => setSaved(false));
  useUnsavedChanges(
    (kindPending || JSON.stringify(input) !== JSON.stringify(initial)) && !saved,
  );
  function update(fields: Partial<PetInput>) {
    setSaved(false);
    setInput((old) => ({ ...old, ...fields }));
  }
  async function save(event: React.FormEvent) {
    event.preventDefault();
    if (busy || !confirmedInput) return;
    setBusy(true);
    setError("");
    try {
      if (input.birthday && input.birthday > today())
        throw Error("생일은 오늘 또는 이전 날짜로 선택해 주세요.");
      await app.dependencies.workspace.savePet(app.account!.id, confirmedInput, pet?.id);
      setSaved(true);
      await app.refresh();
      app.notify(
        pet ? "프로필을 수정했어요." : "새 친구의 기록 공간을 만들었어요.",
      );
      router.push("/home");
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className={`${profileStyles.page} ${pet ? profileStyles.editPage : ""}`}>
      <PetManagementBackLink href="/pets">반려동물 관리</PetManagementBackLink>
      <PetIntroductionHeading variant={pet ? "edit" : "create"} />
      <form onSubmit={save} className={profileStyles.form}>
        <section className={profileStyles.fields}>
          <PetProfileFields
            input={input}
            change={(key, value) => update({ [key]: value })}
            demo
            largePhoto={Boolean(pet)}
            onBirthdaySelection={(selection) => {
              const full = isCalendarDate(selection);
              update({ birthday: full ? selection : "", birthDatePreview: selection && !full ? selection : undefined });
            }}
            kindField={kindField}
            legacyKindLabel={input.species === "OTHER" ? input.speciesDetail : undefined}
            photo={<PhotoPicker allowRemove={!pet} value={input.photoUrl} onChange={(photoUrl) => update({ photoUrl })} />}
          />
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button className="button primary full" disabled={busy || !confirmedInput}>
            {busy
              ? "저장하는 중…"
              : pet
                ? "프로필 저장하기"
                : "함께 기록 시작하기"}
            <Icon name="arrow" size={17} />
          </button>
        </section>
      </form>
    </div>
  );
}
