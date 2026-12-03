import { useEffect, useRef, useState, type FormEvent } from "react";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { CollectionHeading } from "@/components/CollectionHeading";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { QuestionAnswer } from "@/components/QuestionAnswer";
import { RecordActionLink } from "@/components/RecordAction";
import { registrationDate } from "@/lib/date";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeEmpty, LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import { ApiError } from "@/lib/http/apiClient";
import { mailboxRequestFailure, type PostcardApi, type PostcardPage } from "../api/postcardApi";
import { useMailboxRequest } from "../hooks/useMailboxRequest";
import { renderQuestion } from "../../question/utils/renderQuestion";
import { postcardStatusLabel } from "../utils/mailboxDetail";
import { canRequestPostcard, createPostcardSubmission, drawMailboxMemory, postcardConsentNotice, type MailboxMemoryApis } from "../utils/mailboxMemory";
import { appendMailboxPage, mailboxAccess, mailboxNextCursor, type mailboxRoute, removeFromMailbox } from "../utils/mailboxView";
import { MailboxUsage, ServerMailboxDetail } from "./ServerMailboxDetail";

type MailboxComposerProps = Omit<MailboxMemoryApis, "api"> & { pet: ServerPet; api: PostcardApi };

export function ServerMailboxScreen({ pet, route, api, member, diaryRead }: {
  pet: ServerPet;
  route: NonNullable<ReturnType<typeof mailboxRoute>>;
} & Omit<MailboxComposerProps, "pet">) {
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
      <MailboxComposer pet={pet} api={api} member={member} diaryRead={diaryRead} />
    </>;
  }

  return <MailboxArchive pet={pet} api={api} mailboxPath={`${garden}/mailbox`} composePath={`${garden}/postcards/new`} />;
}

function MailboxComposer({ pet, api, member, diaryRead }: MailboxComposerProps) {
  const petId = pet.id;
  const router = useRouter();
  const request = useMailboxRequest(petId);
  const active = useRef<AbortController | null>(null);
  const [submit] = useState(() => createPostcardSubmission(api, petId));
  const [memory, setMemory] = useState<Awaited<ReturnType<typeof drawMailboxMemory>>>();
  const [consent, setConsent] = useState(false);
  const [drawing, setDrawing] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string>();
  const [usageVersion, setUsageVersion] = useState(0);

  useEffect(() => () => active.current?.abort(), []);

  async function draw() {
    if (active.current) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    active.current = controller;
    setDrawing(true);
    setConsent(false);
    setMemory(undefined);
    setError(undefined);
    try {
      const result = await drawMailboxMemory({ api, member, diaryRead }, petId, controller.signal);
      if (scope.current()) setMemory(result);
    } catch (cause) {
      const message = scope.error(mailboxRequestFailure(cause, "기억을 뽑지 못했어요."));
      if (message !== undefined) setError(message);
    } finally {
      active.current = null;
      if (scope.current()) setDrawing(false);
    }
  }

  const source = memory?.kind === "memory" ? memory.source : undefined;
  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (active.current) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    const pending = submit(source, consent);
    if (!pending) return;
    active.current = controller;
    setSubmitting(true);
    setError(undefined);
    try {
      const href = await pending;
      if (scope.current()) router.push(href);
    } catch (cause) {
      const message = scope.error(mailboxRequestFailure(cause, "엽서를 요청하지 못했어요."));
      if (message !== undefined) {
        setError(message);
        setSubmitting(false);
        if (cause instanceof ApiError && cause.status === 409) setUsageVersion((version) => version + 1);
      }
      active.current = null;
    }
  }

  return <>
    <MailboxUsage key={usageVersion} petId={petId} api={api} />
    <form onSubmit={generate}>
      <div className={lifeStyles.twoGrid}>
        <section className={lifeStyles.panel}>
          <h2>기억 뽑기</h2>
          <p>내가 쓴 다이어리와 질문 답변 중에서 하나를 뽑아요.</p>
          <button className="button secondary full" type="button" disabled={drawing || submitting} onClick={() => void draw()}>
            <Icon name="shuffle" size={18} />
            {drawing ? "기억을 뽑는 중…" : memory?.kind === "memory" ? "다시 뽑기" : "기억 뽑기"}
          </button>
          <div aria-live="polite">
            {memory?.kind === "empty" && <div className={lifeStyles.drawnMemory}>
              <p>{memory.title}</p>
              <div className={lifeStyles.inlineActions}>
                {memory.links.map(({ href, label }) => <Link className="text-link" key={href} href={href}>{label}</Link>)}
              </div>
            </div>}
            {memory?.kind === "memory" && <div className={lifeStyles.drawnMemory}>
              {"question" in memory && memory.question !== undefined
                ? <QuestionAnswer question={renderQuestion(pet.name, memory.question)} answer={memory.content} />
                : <p>{memory.content}</p>}
              {memory.photoUrl && <div className={lifeStyles.sourcePhoto}>
                <Photo src={memory.photoUrl} alt="뽑힌 기억의 사진" />
              </div>}
            </div>}
          </div>
        </section>
        <section className={lifeStyles.panel}>
          <h2>엽서 요청</h2>
          <label className={lifeStyles.checkLabel}>
            <input type="checkbox" checked={consent} disabled={!source || submitting} onChange={(event) => setConsent(event.target.checked)} />
            <span>{postcardConsentNotice}</span>
          </label>
          <button className="button primary full" type="submit" disabled={drawing || submitting || !canRequestPostcard(source, consent)}>
            <Icon name="mail" size={17} />
            {submitting ? "요청하는 중…" : "이 기억으로 엽서 요청하기"}
          </button>
          <LifeStatus error={error} />
        </section>
      </div>
    </form>
  </>;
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
      composePath={composePath}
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
              <span className="badge">{postcardStatusLabel[card.status]}</span>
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
