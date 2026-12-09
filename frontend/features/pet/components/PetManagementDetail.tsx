"use client";

import Link from "next/link";
import profileStyles from "./PetProfileForm.module.css";
import { PetManagementBackLink } from "./PetManagementBackLink";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useLayoutEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import type { createPetManagementApi } from "../api/petManagementApi";
import { PetManagementMode } from "./PetManagementMode";
import { PetManagementEditor } from "./PetManagementEditor";
import { modeEntry, petManagementModeHref } from "../utils/petManagementMode";
import {
  loadPetManagementDetail,
  petDetailScreen,
  type PetDetailSession,
  type PetDetailState,
} from "../utils/petManagementDetail";

// 조회 중과 오류 화면에서도 진입 경로에 맞는 복귀 링크를 제공한다.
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
        <DetailLoginRequired href={href} message="프로필을 관리하려면 로그인해 주세요." />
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
  const [attempt, setAttempt] = useState(0);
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
    return <><BackLink back={entry.waitingBack} /><p className="visually-hidden" role="status">프로필을 불러오고 있어요…</p></>;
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
    setState({ status: "loading" });
    setAttempt((previous) => previous + 1);
  }

  // 모드 변경 버튼과 기존 직접 주소는 각각 목록과 수정 화면으로 돌아간다.
  if (entry.viewOnLoad === "mode") {
    const { backLabel, returnHref } = entry;
    function closeMode() {
      router.replace(returnHref);
    }

    return (
      <PetManagementMode
        pet={pet}
        changeMode={api.changeMode}
        href={href}
        backLabel={backLabel}
        onBack={closeMode}
        onSaved={closeMode}
        onReload={reloadProfile}
      />
    );
  }
  return (
    <PetManagementEditor
      pet={pet}
      api={api}
      href={href}
      onClose={() => router.replace(entry.waitingBack.href)}
    />
  );
}
