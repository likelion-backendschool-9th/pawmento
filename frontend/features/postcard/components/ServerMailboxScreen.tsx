import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionLink } from "@/components/RecordAction";
import { registrationDate } from "@/lib/date";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeEmpty, LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import { mailboxRequestFailure, mailboxUsageFailure, type PostcardApi, type PostcardPage } from "../api/postcardApi";
import { useMailboxQuery, useMailboxRequest } from "../hooks/useMailboxRequest";
import { appendMailboxPage, loadMailboxUsage, mailboxAccess, mailboxNextCursor, type mailboxRoute, removeFromMailbox } from "../utils/mailboxView";
import { ServerMailboxDetail } from "./ServerMailboxDetail";

const statusLabel = { PROCESSING: "만드는 중", COMPLETED: "완성", FAILED: "생성 실패" };

export function ServerMailboxScreen({ pet, route, api }: {
  pet: ServerPet;
  route: NonNullable<ReturnType<typeof mailboxRoute>>;
  api: PostcardApi;
}) {
  const access = mailboxAccess(pet);
  if (access.kind !== "mailbox") {
    return <CollectionHeading title="기억의 우체통" body={access.notice} />;
  }

  const garden = `/pets/${pet.id}/garden`;
  if (route === "compose") {
    return <>
      <CollectionHeading title="엽서 만들기">
        <RecordActionLink icon="mail" href={`${garden}/mailbox`}>우체통으로</RecordActionLink>
      </CollectionHeading>
      <MailboxUsage petId={pet.id} api={api} />
    </>;
  }

  return <MailboxArchive pet={pet} api={api} mailboxPath={`${garden}/mailbox`} composePath={`${garden}/postcards/new`} />;
}

function MailboxUsage({ petId, api }: { petId: string; api: PostcardApi }) {
  const load = useCallback((signal: AbortSignal) => loadMailboxUsage("mailbox", petId, api, signal), [api, petId]);
  const result = useMailboxQuery(petId, load, mailboxUsageFailure);
  if (!result || "error" in result) return <LifeStatus loading={!result} error={result?.error} />;

  const { showBeta, remainingLabel, limitNotice } = result.data;
  return <div className={lifeStyles.toolbar} role="status">
    {showBeta && <span className="badge">베타</span>}
    <strong>{remainingLabel}</strong>
    <small>{limitNotice}</small>
  </div>;
}

function MailboxArchive({ pet, api, mailboxPath, composePath }: {
  pet: ServerPet;
  api: PostcardApi;
  mailboxPath: string;
  composePath: string;
}) {
  const router = useRouter();
  const { cardId } = useParams<{ cardId?: string }>();
  const search = useSearchParams();
  // 목록 주소에서 상세를 열면 이미 불러온 페이지를 유지한다.
  const detailId = cardId ?? search.get("postcardId");
  const petId = pet.id;
  const request = useMailboxRequest(petId);
  const [page, setPage] = useState<PostcardPage>();
  const [pendingPage, setPendingPage] = useState<{ cursor?: number } | null>({});
  const [listError, setListError] = useState<string>();

  useEffect(() => {
    if (detailId !== null || !pendingPage) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;

    void api.list({ petId, cursor: pendingPage.cursor }, controller.signal).then((next) => {
      if (!scope.current()) return;
      setPage((current) => appendMailboxPage(current, next));
      setPendingPage(null);
    }, (cause: unknown) => {
      const error = scope.error(mailboxRequestFailure(cause, "보관함을 불러오지 못했어요."));
      if (error === undefined) return;
      setListError(error);
      setPendingPage(null);
    });
    return () => controller.abort();
  }, [api, detailId, pendingPage, petId, request]);

  if (detailId !== null) {
    if (!/^[1-9]\d*$/.test(detailId)) {
      return <LifeEmpty title="엽서를 찾을 수 없어요" body="엽서 주소를 확인해 주세요." href={mailboxPath} action="보관함으로" />;
    }
    return <ServerMailboxDetail
      key={detailId}
      pet={pet}
      api={api}
      postcardId={detailId}
      mailboxPath={mailboxPath}
      onRemoved={(postcardId) => {
        setPage((current) => removeFromMailbox(current, postcardId));
        router.replace(mailboxPath);
      }}
    />;
  }

  const nextCursor = mailboxNextCursor(page);
  function loadPage(cursor?: number) {
    setListError(undefined);
    setPendingPage({ cursor });
  }

  return <>
    <CollectionHeading title="기억의 우체통">
      <RecordActionLink icon="mail" href={composePath}>엽서 만들기</RecordActionLink>
    </CollectionHeading>
    <MailboxUsage petId={petId} api={api} />
    <section aria-label="보관함">
      <h2>보관함</h2>
      {page && (page.items.length ? <div className={lifeStyles.threeGrid}>
        {page.items.map((card) => (
          <Link className={lifeStyles.postcardCard} key={card.postcardId} href={`${mailboxPath}?postcardId=${card.postcardId}`}>
            <section>
              <span className="badge">{statusLabel[card.status]}</span>
              <h2>{card.title}</h2>
              {card.text && <p>{card.text}</p>}
              <small>{registrationDate(card.createdAt)}</small>
            </section>
          </Link>
        ))}
      </div> : nextCursor === undefined && <LifeEmpty title="보관함이 비어 있어요" body="엽서를 만들면 여기에 모여요." />)}
      <LifeStatus loading={pendingPage !== null} error={listError} />
      <div className={lifeStyles.inlineActions}>
        {nextCursor !== undefined && <button
          className="button secondary"
          type="button"
          disabled={pendingPage !== null}
          onClick={() => loadPage(nextCursor)}
        >
          더 보기
        </button>}
        {!page && listError && <button className="button secondary" type="button" onClick={() => loadPage()}>
          다시 불러오기
        </button>}
      </div>
    </section>
  </>;
}
