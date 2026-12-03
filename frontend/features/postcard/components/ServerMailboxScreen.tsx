import { useEffect, useState } from "react";
import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionLink } from "@/components/RecordAction";
import { ApplicationError } from "@/lib/application/ApplicationError";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import type { PostcardApi } from "../api/postcardApi";
import { loadMailboxUsage, mailboxAccess, type mailboxRoute, type mailboxUsageView } from "../utils/mailboxView";

type UsageResult = { usage: ReturnType<typeof mailboxUsageView> } | { error: string };

export function ServerMailboxScreen({ pet, route, api }: {
  pet: ServerPet;
  route: NonNullable<ReturnType<typeof mailboxRoute>>;
  api: PostcardApi;
}) {
  const { id } = pet;
  const access = mailboxAccess(pet);
  const { kind } = access;
  const [result, setResult] = useState<UsageResult>();

  useEffect(() => {
    const controller = new AbortController();
    const request = loadMailboxUsage(kind, id, api, controller.signal);
    if (!request) return;
    void request.then((usage) => {
      if (!controller.signal.aborted) setResult({ usage });
    }, (cause: unknown) => {
      if (!controller.signal.aborted) setResult({
        error: cause instanceof ApplicationError ? cause.message : "엽서 남은 횟수를 불러오지 못했어요.",
      });
    });
    return () => controller.abort();
  }, [api, id, kind]);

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
