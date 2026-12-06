"use client";

import { useLayoutEffect, useState } from "react";
import Link from "next/link";
import { useApp } from "@/app/AppProvider";
import { ServerPetSelectButton } from "./ServerPetSelectButton";
import { MyFamilyPets } from "../../family/components/MyFamilyPets";
import type { ManagedPet } from "../types/ManagedPet";
import {
  loadPetManagementList,
  petListScreen,
  type PetListSession,
  type PetListState,
} from "../utils/petManagementList";
import { managedPetBirthInfo } from "../utils/managedPetBirthInfo";
import { PetManagementCard, PetManagementHeading } from "./PetManagementCard";
import { PetManagementTabs } from "./PetManagementTabs";
import { PetList } from "./PetScreens";
import listStyles from "./PetManagementList.module.css";

export function PetManagementList() {
  const { account, sessionReady, sessionSource, dependencies } = useApp();
  const session = {
    ready: sessionReady,
    source: sessionSource,
    accountId: account?.id ?? null,
  };
  const screen = petListScreen(session);

  if (screen === "loading") return <ListLoading />;
  if (screen === "demo") return <PetList />;
  if (screen === "login-required") return <LoginRequired />;

  return (
    <ServerList
      key={session.accountId}
      session={session}
      listMine={dependencies.petManagement.listMine}
    />
  );
}

function ServerList({ session, listMine }: {
  session: PetListSession;
  listMine: () => Promise<ManagedPet[]>;
}) {
  const [state, setState] = useState<PetListState>({ status: "loading" });
  const [mode, setMode] = useState<ManagedPet["mode"]>("ACTIVE");
  const [attempt, setAttempt] = useState(0);
  const { ready, source, accountId } = session;

  useLayoutEffect(() => {
    let current: PetListSession | null = { ready, source, accountId };
    void loadPetManagementList(() => current, listMine, setState);
    return () => {
      current = null;
    };
  }, [accountId, attempt, listMine, ready, source]);

  if (state.status === "login-required") return <LoginRequired />;

  return (
    <>
      <PetManagementHeading familyJoin />
      <PetManagementTabs value={mode} onChange={setMode}>
      {state.status === "loading" && <ListLoading />}
      {state.status === "error" && (
        <div className="error" role="alert">
          <span>{state.message}</span>
          <button
            type="button"
            className="text-link"
            onClick={() => setAttempt((previous) => previous + 1)}
          >
            다시 시도
          </button>
        </div>
      )}
      {state.status === "ready" &&
        (state.pets.length ? (
          <div className={listStyles.cards}>
            {state.pets.filter((pet) => pet.mode === mode).map((pet) => (
              <ManagedPetCard key={pet.id} pet={pet} />
            ))}
          </div>
        ) : null)}
      {/* 가족 반려동물은 내 목록 조회의 성공 여부와 따로 불러온다 */}
      <MyFamilyPets mode={mode} showEmpty={state.status === "ready" && !state.pets.some((pet) => pet.mode === mode)} />
      </PetManagementTabs>
    </>
  );
}

function ListLoading() {
  return (
    <div className="loading-bar" role="status">
      반려동물 목록을 불러오고 있어요…
    </div>
  );
}

function LoginRequired() {
  return (
    <div className="error" role="alert">
      <span>반려동물 목록을 보려면 로그인해 주세요.</span>
      <Link className="text-link" href="/sign-in?returnTo=/pets">
        로그인
      </Link>
    </div>
  );
}

function ManagedPetCard({ pet }: { pet: ManagedPet }) {
  const birth = managedPetBirthInfo(pet);
  return <PetManagementCard name={pet.name} photo={pet.profilePhotoUrl}
    mode={pet.mode} role="OWNER"
    birth={<span className={listStyles.birthInfo}>{pet.birthday ? pet.birthday.replaceAll("-", ".") : birth.value === "—" ? "생일 미등록" : birth.value}{birth.age && <small>{birth.age}</small>}</span>}
    profileHref={`/pets/manage/${encodeURIComponent(pet.id)}`}>
    <ServerPetSelectButton petId={pet.id} indicateCurrent />
  </PetManagementCard>;
}
