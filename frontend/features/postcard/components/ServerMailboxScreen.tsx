import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionLink } from "@/components/RecordAction";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import { mailboxUsageFailure, type PostcardApi } from "../api/postcardApi";
import { loadMailboxUsage, mailboxAccess, type mailboxRoute, type mailboxUsageView } from "../utils/mailboxView";

type UsageResult = { usage: ReturnType<typeof mailboxUsageView> } | { error: string };

export function ServerMailboxScreen({ pet, route, api }: {
  pet: ServerPet;
  route: NonNullable<ReturnType<typeof mailboxRoute>>;
  api: PostcardApi;
}) {
  const { account, sessionGeneration, isHttpSessionCurrent } = useApp();
  const { expire } = useSelectedPetContext();
  const accountId = account?.id;
  const { id } = pet;
  const access = mailboxAccess(pet);
  const { kind } = access;
  const [result, setResult] = useState<UsageResult>();

  useEffect(() => {
    if (!accountId) return;
    const controller = new AbortController();
    const request = loadMailboxUsage(kind, id, api, controller.signal);
    if (!request) return;
    void request.then((usage) => {
      if (!controller.signal.aborted) setResult({ usage });
    }, (cause: unknown) => {
      const failure = mailboxUsageFailure(cause);
      // 화면을 떠난 뒤에도 같은 인증 세대의 401은 처리한다.
      if (failure.kind === "session-lost") {
        if (isHttpSessionCurrent(accountId, sessionGeneration)) expire();
        return;
      }
      if (!controller.signal.aborted) setResult({ error: failure.message });
    });
    return () => controller.abort();
  }, [accountId, api, expire, id, isHttpSessionCurrent, kind, sessionGeneration]);

  if (access.kind !== "mailbox") {
    return <CollectionHeading title="기억의 우체통" body={access.notice} />;
  }

  const compose = route === "compose";
  const garden = `/pets/${id}/garden`;
  return <>
    <CollectionHeading title={compose ? "엽서 만들기" : "기억의 우체통"}>
      <RecordActionLink icon="mail" href={compose ? `${garden}/mailbox` : `${garden}/postcards/new`}>
        {compose ? "우체통으로" : "엽서 만들기"}
      </RecordActionLink>
    </CollectionHeading>
    {result && "usage" in result ? <div className={lifeStyles.toolbar} role="status">
      {result.usage.showBeta && <span className="badge">베타</span>}
      <strong>{result.usage.remainingLabel}</strong>
      <small>{result.usage.limitNotice}</small>
    </div> : <LifeStatus loading={!result} error={result?.error} />}
  </>;
}
