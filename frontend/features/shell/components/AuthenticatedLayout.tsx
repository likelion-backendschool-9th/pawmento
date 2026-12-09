"use client";
import { ServerWalkScreen } from "../../map/components/ServerWalkScreen";
import { WalkPetAccessBoundary } from "../../map/hooks/WalkPetAccessBoundary";
import { serverWalkMapRoute } from "../../map/utils/serverWalkMapRoute";
import { ServerMemoryPinScreen } from "../../map/components/ServerMemoryPinScreen";
import { serverMemoryMapRoute } from "../../map/utils/serverMemoryMapRoute";
import { questionWriteRoute } from "../../question/utils/questionWriteView";
import { ServerQuestionWriter } from "../../question/components/ServerQuestionWriter";
import { questionReadRoute } from "../../question/api/questionReadApi";
import { ServerQuestionScreen } from "../../question/components/ServerQuestionScreen";
import { useSyncExternalStore } from "react";
import { redirect, RedirectType, usePathname, useRouter, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { AuthScreen } from "@/features/member/components/AuthScreen";
import { resolveProtectedAccess } from "@/features/member/utils/access";
import { consentPath } from "@/features/member/consent";
import { SessionRecovery } from "@/features/member/components/SessionRecovery";
import { isAdminPath, isHttpEntryRoute } from "../utils/httpEntryRoute";
import { AdminWorkspace } from "@/features/admin/components/AdminWorkspace";
import { EmptyState } from "./WorkspaceUi";
import { SelectedServerPetProvider, useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { petRemovalHold } from "../../pet/utils/petRemovalHold";
import { ServerHomeScreen } from "../../pet/components/ServerHomeScreen";
import { DiaryConsentBoundary } from "../../diary/hooks/DiaryConsentContext";
import { DiarySubmissionBoundary } from "../../diary/hooks/DiarySubmissionContext";
import { submissionFlow } from "../../diary/utils/submissionCheck";
import { ServerDiaryWriter } from "../../diary/components/ServerDiaryWriter";
import { diaryWriteRoute } from "../../diary/utils/diaryWriteView";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import { DiaryReadBoundary, ServerDiaryScreen } from "../../diary/components/ServerDiaryScreen";
import { diaryReadRoute } from "../../diary/utils/diaryReadView";
import { ServerMailboxScreen } from "../../postcard/components/ServerMailboxScreen";
import { mailboxRoute } from "../../postcard/utils/mailboxView";
import { Shell } from "./AppShell";
import { useCurrentPet } from "../../pet/hooks/PetContext";
import { legacyPetModeId, petManagementModeHref } from "../../pet/utils/petManagementMode";
import { emptyPetEntry, hidesAppMenu } from "../../pet/utils/emptyPetEntry";

export function AuthenticatedLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  const app = useApp();
  const pathname = usePathname();
  const search = useSearchParams();
  const router = useRouter();
  const pet = useCurrentPet();
  const adminRoute = isAdminPath(pathname);
  const query = search.toString();
  const access = resolveProtectedAccess(app.sessionReady, app.account, app.sessionError);
  const signOutFromAdmin = () => {
    void app.signOut().then(() => router.replace("/")).catch(() => undefined);
  };

  if (access === "loading") {
    return (
      <main className="route-loading" role="status">
        로그인 상태를 확인하고 있어요…
      </main>
    );
  }
  if (access === "recovery-required") {
    const retrySignOut = adminRoute && app.recoveryAction === "sign-out" ? signOutFromAdmin : undefined;
    return <SessionRecovery onRetry={retrySignOut} />;
  }
  if (access === "login-required" || !app.account)
    return <AuthScreen returnTo={pathname + (query ? `?${query}` : "")} />;
  // 지금 버전 약관에 동의하지 않았으면 동의 화면을 먼저 거친다. 동의하면 이 주소로 돌아온다 (#506-S12)
  if (access === "consent-required") redirect(consentPath(pathname + (query ? `?${query}` : "")));
  if (adminRoute && (app.sessionSource === "http" || app.account.role !== "ADMIN")) {
    return <AdminWorkspace
      key={`${app.account.id}:${app.sessionGeneration}`}
      pathname={pathname}
      allowed={app.account.role === "ADMIN"}
      onSignOut={signOutFromAdmin}
    />;
  }
  if (app.sessionSource === "http") return (
    <SelectedServerPetProvider key={`${app.account.id}:${app.sessionGeneration}`}>
      <WalkPetAccessBoundary />
      <DiaryReadBoundary><DiaryConsentBoundary><DiarySubmissionBoundary key={submissionFlow(pathname)}><HttpExperience pathname={pathname}>{children}</HttpExperience></DiarySubmissionBoundary></DiaryConsentBoundary></DiaryReadBoundary>
    </SelectedServerPetProvider>
  );
  return (
    <Shell key={`${app.sessionSource}:${app.account.id}`} pet={pet} route={pathname}>
      {app.sessionSource === "demo" && app.loading && (
        <div className="loading-bar" role="status">
          기록을 불러오고 있어요…
        </div>
      )}
      {app.sessionSource === "demo" && app.error && (
        <div className="error" role="alert">
          {app.error}
          <button
            className="text-link"
            onClick={() => void app.refresh().catch(() => undefined)}
          >
            다시 시도
          </button>
        </div>
      )}
      {app.loading && !app.state.selectedPetId
        ? null
        : app.error && !app.state.selectedPetId
          ? null
          : children}
    </Shell>
  );
}

function HttpExperience({ pathname, children }: { pathname: string; children: React.ReactNode }) {
  const { dependencies } = useApp();
  const { state, shownPet, recheckState, explicitPetId, entryPending } = useSelectedPetContext();
  const removalHeldPetId = useSyncExternalStore(petRemovalHold.subscribe, petRemovalHold.get, () => null);
  const modePetId = legacyPetModeId(pathname);
  if (modePetId) redirect(petManagementModeHref(modePetId, "direct"));
  // 함께하는 아이가 0마리면 일반 화면의 내용·요청을 열기 전에 첫 선택으로 바꾼다(#626-S3)
  const entry = emptyPetEntry(pathname, explicitPetId, state, recheckState, entryPending, removalHeldPetId);
  if (entry === "welcome") redirect("/welcome", RedirectType.replace);
  // 0마리 최초 설정과 확인 중인 화면에는 일반 메뉴를 두지 않는다(#626 최초 설정 경계)
  const bare = hidesAppMenu(pathname, entry, state, recheckState);
  if (entry !== "open") return <Shell pet={undefined} route={pathname} bare>
    {entry === "failed" ? <ServerPetStatus /> : <p className="visually-hidden" role="status">함께하는 친구를 확인하고 있어요…</p>}
  </Shell>;
  const pet = state.status === "ready" ? state.pet ?? undefined : undefined;
  const write = diaryWriteRoute(pathname);
  const memoryMap = serverMemoryMapRoute(pathname);
  const walkMap = serverWalkMapRoute(pathname);
  const questionWrite = questionWriteRoute(pathname);
  const diary = pet ? diaryReadRoute(pathname, pet.id) : null;
  const mailbox = pet ? mailboxRoute(pathname, pet.id) : null;
  const question = pet ? questionReadRoute(pathname, pet.id) : null;
  const home = pathname === "/home" || /^\/pets\/[1-9]\d*(?:\/garden)?$/.test(pathname);
  // 화면 틀은 같은 아이를 다시 확인하는 동안에도 그 아이의 모드로 둔다(#1007-S25). 본문은 확인을 마친 아이로만 연다
  return <Shell pet={shownPet ?? undefined} route={pathname} bare={bare}>
    {walkMap ? <ServerWalkScreen key={pathname} route={walkMap} /> : isHttpEntryRoute(pathname) ? children : memoryMap ? <ServerMemoryPinScreen key={memoryMap.petId} petId={memoryMap.petId} /> : questionWrite ? <ServerQuestionWriter key={`${questionWrite.petId}:${pathname}`} route={questionWrite} /> : write ? <ServerDiaryWriter key={`${write.petId}:${pathname}`} petId={write.petId} diaryId={write.diaryId} /> : diary && pet ? <ServerDiaryScreen key={`${pet.id}:${pet.mode}:${pathname}`} pet={pet} route={diary} /> :
      question && pet ? <ServerQuestionScreen key={`${pet.id}:${pet.mode}:${pathname}`} pet={pet} route={question} /> :
      mailbox && pet ? <ServerMailboxScreen key={`${pet.id}:${pet.mode}:${pet.accessRole}:${pathname}`} pet={pet} route={mailbox} api={dependencies.postcards} member={dependencies.member} diaryRead={dependencies.diaryRead} /> : home ? <ServerHomeScreen /> :
      state.status !== "ready" ? <ServerPetStatus /> : <EmptyState title="기록 화면을 연결하고 있어요" body="다이어리와 질문 화면 연결을 준비하고 있어요." href="/home" action="홈으로" />}
  </Shell>;
}
