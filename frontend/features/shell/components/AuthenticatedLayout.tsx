"use client";
import { usePathname, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { AuthScreen } from "@/features/member/components/AuthScreen";
import { resolveProtectedAccess } from "@/features/member/utils/access";
import { SessionRecovery } from "@/features/member/components/SessionRecovery";
import { isHttpEntryRoute } from "../utils/httpEntryRoute";
import { EmptyState } from "./WorkspaceUi";
import { Shell } from "./AppShell";
import { useCurrentPet } from "../../pet/hooks/PetContext";

export function AuthenticatedLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  const app = useApp();
  const pathname = usePathname();
  const search = useSearchParams();
  const pet = useCurrentPet();
  const query = search.toString();
  const access = resolveProtectedAccess(app.sessionReady, app.account, app.sessionError);
  if (access === "loading") {
    return (
      <main className="route-loading" role="status">
        로그인 상태를 확인하고 있어요…
      </main>
    );
  }
  if (access === "recovery-required") return <SessionRecovery />;
  if (access === "login-required" || !app.account)
    return <AuthScreen returnTo={pathname + (query ? `?${query}` : "")} />;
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
      {app.sessionSource === "http" ? (
        isHttpEntryRoute(pathname) ? children : (
          <EmptyState
            title="기록 공간을 연결하고 있어요"
            body="아이 선택과 기록 화면 연결을 준비하고 있어요. 등록한 친구와 가족 정보는 반려동물 관리에서 확인할 수 있어요."
            href="/pets"
            action="반려동물 관리"
          />
        )
      ) : app.loading && !app.state.selectedPetId
        ? null
        : app.error && !app.state.selectedPetId
          ? null
          : children}
    </Shell>
  );
}
