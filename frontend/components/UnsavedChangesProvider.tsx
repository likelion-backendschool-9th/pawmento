"use client";
import { createContext, useContext, useEffect, useLayoutEffect, useRef, useState } from "react";
import {
  createUnsavedChangesGuard,
  unsavedChangesMessage,
} from "../lib/unsavedChanges";
import { guardHistoryNavigation, isSamePage } from "../lib/historyNavigation";
const Context = createContext<ReturnType<
  typeof createUnsavedChangesGuard
> | null>(null);
export function UnsavedChangesProvider({
  children,
}: {
  children: React.ReactNode;
}) {
  const [guard] = useState(() =>
    createUnsavedChangesGuard(() => window.confirm(unsavedChangesMessage)),
  );
  useLayoutEffect(() => {
    const unload = (event: BeforeUnloadEvent) => {
      if (guard.isDirty()) event.preventDefault();
    };
    const click = (event: MouseEvent) => {
      const link =
        event.target instanceof Element ? event.target.closest("a") : null;
      if (
        event.defaultPrevented ||
        !link ||
        isSamePage(window.location.href, link.href) ||
        link.hasAttribute("download") ||
        (link.target && link.target !== "_self")
      )
        return;
      if (!guard.confirmNavigation()) {
        event.preventDefault();
        event.stopPropagation();
      }
    };
    const stopHistoryGuard = guardHistoryNavigation(window, guard.confirmNavigation);
    window.addEventListener("beforeunload", unload);
    document.addEventListener("click", click, true);
    return () => {
      stopHistoryGuard();
      window.removeEventListener("beforeunload", unload);
      document.removeEventListener("click", click, true);
    };
  }, [guard]);
  return <Context.Provider value={guard}>{children}</Context.Provider>;
}
function useGuard() {
  const guard = useContext(Context);
  if (!guard) throw Error("UnsavedChangesProvider is required");
  return guard;
}
export function useConfirmNavigation() {
  return useGuard().confirmNavigation;
}
// onLeave는 "저장하지 않고 나가기"를 확정했을 때 불린다. 화면 전환이 끝나기 전에도 대기 중인 저장을 버릴 수 있다
export function useUnsavedChanges(dirty: boolean, onLeave?: () => void) {
  const guard = useGuard();
  const leave = useRef(onLeave);
  useEffect(() => { leave.current = onLeave; }, [onLeave]);
  useLayoutEffect(() => {
    if (dirty) return guard.register(() => leave.current?.());
  }, [dirty, guard]);
}
