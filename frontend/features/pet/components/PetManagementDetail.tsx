"use client";

import Link from "next/link";
import { Icon } from "@/components/Icon";
import profileStyles from "./PetProfileForm.module.css";
import { PetManagementBackLink } from "./PetManagementBackLink";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useLayoutEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { Photo } from "@/components/Photo";
import styles from "../../shell/components/Workspace.module.css";
import { PageHeading } from "../../shell/components/WorkspaceUi";
import { serverPetSpeciesName } from "../types/petSpecies";
import type { createPetManagementApi } from "../api/petManagementApi";
import { ManagedPetBirthInfo } from "./ManagedPetBirthInfo";
import { PetManagementRemoval } from "./PetManagementRemoval";
import { PetManagementMode } from "./PetManagementMode";
import { PetManagementEditor } from "./PetManagementEditor";
import { modeEntry, petManagementModeHref } from "../utils/petManagementMode";
import {
  loadPetManagementDetail,
  petDetailScreen,
  type PetDetailSession,
  type PetDetailState,
} from "../utils/petManagementDetail";

// 관리 상세의 복귀 링크. 프로필 화면은 목록으로 돌아가고, 읽는 중·오류 화면은 조회가 끝난 뒤 링크가 바뀌지 않게 진입 경로를 따른다
function BackLink({ back }: { back: { label: string; href: string } }) {
  return <PetManagementBackLink href={back.href}>{back.label}</PetManagementBackLink>;
}

export function PetManagementDetail() {
  const { managedPetId: petId } = useParams<{ managedPetId: string }>();
  const entry = modeEntry(useSearchParams(), petId);
  const { account, sessionReady, sessionSource, dependencies } = useApp();
  const session = { ready: sessionReady, source: sessionSource, accountId: account?.id ?? null, petId };
  const screen = petDetailScreen(session);
  const href = entry.returnHref
    ? petManagementModeHref(petId, entry.returnHref === "/pets" ? "change" : "direct")
    : `/pets/manage/${encodeURIComponent(petId)}`;

  if (screen === "server") {
    return (
      <div className={profileStyles.entry}>
        <ServerDetail
          key={JSON.stringify([session.accountId, href])}
          session={session}
          api={dependencies.petManagement}
          href={href}
          entry={entry}
        />
      </div>
    );
  }
  return (
    <div className={profileStyles.entry}>
      <BackLink back={entry.waitingBack} />
      {screen === "loading" ? (
        <p className="loading-bar" role="status">로그인 상태를 확인하고 있어요…</p>
      ) : (
        <DetailLoginRequired href={href} message="서버에 등록된 프로필을 보려면 로그인해 주세요." />
      )}
    </div>
  );
}

function DetailLoginRequired({ href, message }: { href: string; message: string }) {
  return (
    <div className="error" role="alert">
      <span>{message}</span>{" "}
      <Link className="text-link" href={`/sign-in?returnTo=${encodeURIComponent(href)}`}>
        로그인
      </Link>
    </div>
  );
}

function ServerDetail({ session, api, href, entry }: {
  session: PetDetailSession;
  api: ReturnType<typeof createPetManagementApi>;
  href: string;
  entry: ReturnType<typeof modeEntry>;
}) {
  const router = useRouter();
  const [state, setState] = useState<PetDetailState>({ status: "loading" });
  const [view, setView] = useState<"profile" | "edit" | "mode">(entry.viewOnLoad);
  const [attempt, setAttempt] = useState(0);
  // 제거에 성공하면 목록 확인 결과와 상관없이 이전 프로필과 수정·모드 변경을 닫는다 (#708-R2)
  const [removed, setRemoved] = useState(false);
  const { get } = api;
  const { accountId, petId, ready, source } = session;

  useLayoutEffect(() => {
    let current: PetDetailSession | null = { accountId, petId, ready, source };
    void loadPetManagementDetail(() => current, get, setState);
    return () => {
      current = null;
    };
  }, [accountId, attempt, get, petId, ready, source]);

  if (state.status === "loading") {
    return <><BackLink back={entry.waitingBack} /><p className="loading-bar" role="status">프로필을 불러오고 있어요…</p></>;
  }
  if (state.status === "login-required") {
    return <><BackLink back={entry.waitingBack} /><DetailLoginRequired href={href} message="프로필을 보려면 로그인해 주세요." /></>;
  }
  if (state.status === "error") {
    return (
      <>
        <BackLink back={entry.waitingBack} />
        <div className="error" role="alert">
          <span>{state.message}</span>{" "}
          {state.retry && (
            <button type="button" className="text-link" onClick={() => setAttempt((previous) => previous + 1)}>
              다시 시도
            </button>
          )}
        </div>
      </>
    );
  }

  const { pet } = state;
  function reloadProfile() {
    setView(entry.viewOnLoad);
    setState({ status: "loading" });
    setAttempt((previous) => previous + 1);
  }

  // 모드 화면의 복귀 링크는 하나만 둔다. 목록 진입은 ‘← 함께하는 친구들’, 프로필·직접 진입은 ‘← 프로필로 돌아가기’다 (#856)
  if (view === "mode") {
    const { backLabel, returnHref } = entry;
    function closeMode() {
      if (returnHref) router.replace(returnHref);
      else setView("profile");
    }

    return (
      <PetManagementMode
        pet={pet}
        changeMode={api.changeMode}
        href={href}
        backLabel={backLabel}
        onBack={closeMode}
        onSaved={returnHref ? closeMode : reloadProfile}
        onReload={reloadProfile}
      />
    );
  }
  if (view === "edit") {
    // 프로필 수정은 프로필에서만 열리므로 복귀 링크는 편집 화면의 ‘← 프로필로 돌아가기’ 하나다 (#856)
    return (
      <PetManagementEditor
        pet={pet}
        api={api}
        href={href}
        onCancel={() => setView("profile")}
        onSaved={reloadProfile}
      />
    );
  }
  return (
    <>
      <BackLink back={{ label: "함께하는 친구들", href: "/pets" }} />
      <div className={styles.detailWrap}>
        {!removed && (
          <PageHeading
            eyebrow="MEET MY LITTLE FRIEND"
            title={`${pet.name}의 프로필`}
            body="등록된 프로필 정보를 확인해요."
          />
        )}
        <section className={styles.petSummary}>
          {!removed && (
            <>
              <Photo src={pet.profilePhotoUrl ?? undefined} alt={`${pet.name} 프로필`} className={styles.petAvatar} />
              <h2>
                <strong>{pet.name}</strong>
                <span>{pet.mode === "GARDEN" ? "기억의 정원" : "함께하는 중"}</span>
              </h2>
              <p>{serverPetSpeciesName(pet)}</p>
              <div className={styles.petStats}>
                <div><strong>{pet.tag}</strong><span>태그</span></div>
                <ManagedPetBirthInfo pet={pet} />
              </div>
              {/* 모드 변경은 관리 카드에서 연다 (#836) */}
              <div className={profileStyles.settingsPanel}>
                <button type="button" className={profileStyles.settingsRow} onClick={() => setView("edit")}>
                  <Icon name="edit" size={18} /><span>프로필 수정</span><Icon name="chevron" size={16} />
                </button>
              </div>
            </>
          )}
          {/* 삭제는 관리 카드 연동(#870) 전까지 #814의 상세 흐름(마지막 아이 확인창·목록 확인)을 그대로 쓴다 */}
          <PetManagementRemoval pet={pet} href={href} onReload={reloadProfile} onRemoved={() => setRemoved(true)} />
        </section>
      </div>
    </>
  );
}
