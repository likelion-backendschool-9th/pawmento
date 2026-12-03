import { useCallback, useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { mailboxRequestFailure } from "../api/postcardApi";

export function useMailboxRequest(petId: string) {
  const { account, sessionGeneration, isHttpSessionCurrent } = useApp();
  const { getSnapshot, expire } = useSelectedPetContext();
  const accountId = account?.id;

  return useCallback((signal: AbortSignal) => {
    const sessionCurrent = () => accountId !== undefined && isHttpSessionCurrent(accountId, sessionGeneration);
    const current = () => {
      const selected = getSnapshot();
      return !signal.aborted && sessionCurrent() && selected.status === "ready"
        && selected.pet?.id === petId && selected.pet.mode === "GARDEN" && selected.pet.accessRole === "OWNER";
    };
    return {
      current,
      error(failure: ReturnType<typeof mailboxRequestFailure>) {
        // 화면을 떠난 뒤에도 같은 인증 세대의 401은 처리한다.
        if (failure.kind === "session-lost") {
          if (sessionCurrent()) expire();
          return;
        }
        if (current()) return failure.message;
      },
    };
  }, [accountId, expire, getSnapshot, isHttpSessionCurrent, petId, sessionGeneration]);
}

export function useMailboxQuery<T>(
  petId: string,
  load: (signal: AbortSignal) => Promise<T> | undefined,
  classify: (cause: unknown) => ReturnType<typeof mailboxRequestFailure>,
) {
  const request = useMailboxRequest(petId);
  const [result, setResult] = useState<{ data: T } | { error: string }>();

  useEffect(() => {
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    const query = load(controller.signal);
    if (!query) return;

    void query.then((data) => {
      if (scope.current()) setResult({ data });
    }, (cause: unknown) => {
      const error = scope.error(classify(cause));
      if (error !== undefined) setResult({ error });
    });
    return () => controller.abort();
  }, [classify, load, request]);

  return result;
}
