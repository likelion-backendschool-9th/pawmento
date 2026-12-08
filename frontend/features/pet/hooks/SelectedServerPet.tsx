"use client";
import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useState, useSyncExternalStore } from "react";
import { useParams, usePathname, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { createPetSelectionHint } from "../utils/petSelectionHint";
import { createSelectionRuns, entryCheckPending } from "../utils/selectionRuns";
import { createServerPetSelection, type AccessRecheckState, type SelectionSaveState } from "../utils/serverPetSelection";
import { legacyPetModeId } from "../utils/petManagementMode";
import type { ServerPet, ServerPetState } from "../types/ServerPet";
import { shownPet } from "../utils/shownPet";

const Context = createContext<({ state: ServerPetState; shownPet: ServerPet | null; saveState: SelectionSaveState; recheckState: AccessRecheckState; explicitPetId: string | undefined; entryPending: boolean; reenter: () => Promise<boolean>; settled: () => Promise<void> } & ReturnType<typeof createServerPetSelection>) | null>(null);
export function SelectedServerPetProvider({ children }: { children: React.ReactNode }) {
  const { account, dependencies, invalidateSession, sessionGeneration, isHttpSessionCurrent } = useApp();
  const [selection] = useState(() => createServerPetSelection(account!.id, dependencies.accessiblePets.get,
    createPetSelectionHint(() => window.localStorage), invalidateSession, () => isHttpSessionCurrent(account!.id, sessionGeneration), Date.now,
    { get: dependencies.petSelection.get, put: dependencies.petSelection.put, list: dependencies.accessiblePets.list }));
  // 진입·탭 복귀·같은 주소 재확인 중 가장 늦게 시작한 확인을 기다릴 수 있게 한다(#870-S2, #887 리뷰)
  const [runs] = useState(createSelectionRuns);
  const snapshot = useSyncExternalStore(selection.subscribe, selection.getSnapshot, selection.getSnapshot);
  const saveState = useSyncExternalStore(selection.subscribe, selection.getSaveSnapshot, selection.getSaveSnapshot);
  const recheckState = useSyncExternalStore(selection.subscribe, selection.getRecheckSnapshot, selection.getRecheckSnapshot);
  const entry = useSyncExternalStore(selection.subscribe, selection.getEntrySnapshot, selection.getEntrySnapshot);
  const entrySettled = useSyncExternalStore(runs.subscribe, runs.isEntrySettled, runs.isEntrySettled);
  const params = useParams<{ petId?: string }>();
  const pathname = usePathname();
  const search = useSearchParams();
  const routePetId = legacyPetModeId(pathname) ? undefined : params.petId;
  const explicit = routePetId ?? (pathname === "/home" ? search.get("petId") ?? undefined : undefined);
  const entryKey = `${pathname}|${explicit ?? ""}`;
  useLayoutEffect(() => {
    selection.activate();
    void runs.track(selection.enter(`${pathname}|${explicit ?? ""}`, explicit, pathname === "/home"), { entry: true });
    return () => selection.cancel();
  }, [selection, runs, pathname, explicit]);
  // 같은 주소에 머문 채 진입 확인을 다시 시작한다. 같은 주소로 replace하면 위 effect가 다시 돌지 않는다(#870-S2)
  const reenter = useCallback(
    () => runs.track(selection.enter(`${pathname}|${explicit ?? ""}`, explicit, pathname === "/home"), { entry: true }),
    [selection, runs, pathname, explicit]);
  useEffect(() => {
    selection.activate();
    return () => selection.dispose(false);
  }, [selection]);
  useEffect(() => {
    const confirm = () => { if (document.visibilityState === "visible") void runs.track(selection.resolve(explicit)); };
    window.addEventListener("focus", confirm);
    document.addEventListener("visibilitychange", confirm);
    return () => {
      window.removeEventListener("focus", confirm);
      document.removeEventListener("visibilitychange", confirm);
    };
  }, [selection, runs, explicit]);
  // URL 변경 직후 effect가 시작되기 전에도 이전 아이와 모드를 표시하지 않는다.
  const state: ServerPetState = explicit !== undefined && snapshot.requestedId !== explicit
    ? { status: "loading", pet: null, requestedId: explicit } : snapshot;
  // 마지막으로 확인한 아이. 같은 아이를 다시 확인하는 동안 화면 틀의 모드 색을 유지한다(#1007-S25)
  const [lastConfirmed, setLastConfirmed] = useState<ServerPet | null>(null);
  if (snapshot.status === "ready" && snapshot.pet && snapshot.pet !== lastConfirmed) setLastConfirmed(snapshot.pet);
  // 주소가 바뀐 첫 렌더링(진입 확인 시작 전)도 확인 중으로 본다(#694 리뷰). 대체된 진입 확인은 최신 확인이 한 번 끝나면 끝난 것으로 본다(#887 재리뷰)
  const entryPending = entryCheckPending(entry, entryKey, entrySettled);
  return <Context.Provider value={{ ...selection, state, shownPet: shownPet(state, lastConfirmed), saveState, recheckState, explicitPetId: explicit, entryPending, reenter, settled: runs.settled }}>{children}</Context.Provider>;
}
export function useOptionalSelectedPetContext() { return useContext(Context); }
export function useSelectedPetContext() {
  const context = useContext(Context);
  if (!context) throw Error("SelectedServerPetProvider is required");
  return context;
}
