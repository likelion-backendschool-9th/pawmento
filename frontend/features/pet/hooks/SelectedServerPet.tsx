"use client";
import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useState, useSyncExternalStore } from "react";
import { useParams, usePathname, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { createPetSelectionHint } from "../utils/petSelectionHint";
import { createServerPetSelection, type AccessRecheckState, type SelectionSaveState } from "../utils/serverPetSelection";
import { legacyPetModeId } from "../utils/petManagementMode";
import type { ServerPetState } from "../types/ServerPet";

const Context = createContext<({ state: ServerPetState; saveState: SelectionSaveState; recheckState: AccessRecheckState; explicitPetId: string | undefined; entryPending: boolean; reenter: () => Promise<boolean> } & ReturnType<typeof createServerPetSelection>) | null>(null);
export function SelectedServerPetProvider({ children }: { children: React.ReactNode }) {
  const { account, dependencies, invalidateSession, sessionGeneration, isHttpSessionCurrent } = useApp();
  const [selection] = useState(() => createServerPetSelection(account!.id, dependencies.accessiblePets.get,
    createPetSelectionHint(() => window.localStorage), invalidateSession, () => isHttpSessionCurrent(account!.id, sessionGeneration), Date.now,
    { get: dependencies.petSelection.get, put: dependencies.petSelection.put, list: dependencies.accessiblePets.list }));
  const snapshot = useSyncExternalStore(selection.subscribe, selection.getSnapshot, selection.getSnapshot);
  const saveState = useSyncExternalStore(selection.subscribe, selection.getSaveSnapshot, selection.getSaveSnapshot);
  const recheckState = useSyncExternalStore(selection.subscribe, selection.getRecheckSnapshot, selection.getRecheckSnapshot);
  const entry = useSyncExternalStore(selection.subscribe, selection.getEntrySnapshot, selection.getEntrySnapshot);
  const params = useParams<{ petId?: string }>();
  const pathname = usePathname();
  const search = useSearchParams();
  const routePetId = legacyPetModeId(pathname) ? undefined : params.petId;
  const explicit = routePetId ?? (pathname === "/home" ? search.get("petId") ?? undefined : undefined);
  const entryKey = `${pathname}|${explicit ?? ""}`;
  useLayoutEffect(() => {
    selection.activate();
    void selection.enter(`${pathname}|${explicit ?? ""}`, explicit, pathname === "/home");
    return () => selection.cancel();
  }, [selection, pathname, explicit]);
  // 같은 주소에 머문 채 진입 확인을 다시 시작한다. 같은 주소로 replace하면 위 effect가 다시 돌지 않는다(#870-S2)
  const reenter = useCallback(
    () => selection.enter(`${pathname}|${explicit ?? ""}`, explicit, pathname === "/home"),
    [selection, pathname, explicit]);
  useEffect(() => {
    selection.activate();
    return () => selection.dispose(false);
  }, [selection]);
  useEffect(() => {
    const confirm = () => { if (document.visibilityState === "visible") void selection.resolve(explicit); };
    window.addEventListener("focus", confirm);
    document.addEventListener("visibilitychange", confirm);
    return () => {
      window.removeEventListener("focus", confirm);
      document.removeEventListener("visibilitychange", confirm);
    };
  }, [selection, explicit]);
  // URL 변경 직후 effect가 시작되기 전에도 이전 아이와 모드를 표시하지 않는다.
  const state: ServerPetState = explicit !== undefined && snapshot.requestedId !== explicit
    ? { status: "loading", pet: null, requestedId: explicit } : snapshot;
  // 주소가 바뀐 첫 렌더링(진입 확인 시작 전)도 확인 중으로 본다(#694 리뷰)
  const entryPending = entry.key !== entryKey || entry.pending;
  return <Context.Provider value={{ ...selection, state, saveState, recheckState, explicitPetId: explicit, entryPending, reenter }}>{children}</Context.Provider>;
}
export function useOptionalSelectedPetContext() { return useContext(Context); }
export function useSelectedPetContext() {
  const context = useContext(Context);
  if (!context) throw Error("SelectedServerPetProvider is required");
  return context;
}
