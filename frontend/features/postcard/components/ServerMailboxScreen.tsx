import { useCallback, useEffect, useId, useRef, useState, type FormEvent } from "react";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { CollectionHeading } from "@/components/CollectionHeading";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { QuestionAnswer } from "@/components/QuestionAnswer";
import { RecordActionLink } from "@/components/RecordAction";
import { registrationDate } from "@/lib/date";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeEmpty, LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import { mailboxRequestFailure, type PostcardApi, type PostcardPage } from "../api/postcardApi";
import { useMailboxRequest } from "../hooks/useMailboxRequest";
import { renderQuestion } from "../../question/utils/renderQuestion";
import { postcardStatusLabel, retryPostcardParam } from "../utils/mailboxDetail";
import {
  canRequestPostcard, createPostcardSubmission, drawMailboxMemory, postcardNoteLimit, postcardOverseasTransferConsentNotice,
  postcardThirdPartyConsentNotice, restoreMailboxMemory, type MailboxMemoryApis,
} from "../utils/mailboxMemory";
import { appendMailboxPage, canRetryPostcardRequest, mailboxAccess, mailboxNextCursor, type mailboxRoute, removeFromMailbox } from "../utils/mailboxView";
import { MailboxOpening, MailboxWaiting, showEnvelopeOpening } from "./MailboxOpening";
import openingStyles from "./MailboxOpening.module.css";
import { MailboxUsage, ServerMailboxDetail } from "./ServerMailboxDetail";

type MailboxComposerProps = Omit<MailboxMemoryApis, "api" | "diaryRead"> & {
  pet: ServerPet;
  api: PostcardApi;
  diaryRead: MailboxMemoryApis["diaryRead"] & Parameters<typeof restoreMailboxMemory>[0]["diaryRead"];
};
type RestoredMemory = Awaited<ReturnType<typeof restoreMailboxMemory>>;
type ComposerMemory = Awaited<ReturnType<typeof drawMailboxMemory>> | Extract<RestoredMemory, { kind: "missing" }>;
type Submission = Awaited<ReturnType<ReturnType<typeof createPostcardSubmission>>>;

export function ServerMailboxScreen({ pet, route, api, member, diaryRead }: {
  pet: ServerPet;
  route: NonNullable<ReturnType<typeof mailboxRoute>>;
} & Omit<MailboxComposerProps, "pet">) {
  const retryPostcardId = useSearchParams().get(retryPostcardParam);
  const access = mailboxAccess(pet);
  if (access.kind !== "mailbox") {
    return <CollectionHeading title="기억의 우체통" body={access.notice} />;
  }

  const garden = `/pets/${pet.id}/garden`;
  if (route === "compose") {
    return <MailboxComposer key={retryPostcardId === null ? "new" : `retry:${retryPostcardId}`}
      pet={pet} api={api} member={member} diaryRead={diaryRead} retryPostcardId={retryPostcardId} />;
  }

  return <MailboxArchive pet={pet} api={api} mailboxPath={`${garden}/mailbox`} composePath={`${garden}/postcards/new`} />;
}

function MailboxComposer({ pet, api, member, diaryRead, retryPostcardId }: MailboxComposerProps & { retryPostcardId: string | null }) {
  const petId = pet.id;
  const { dependencies: { questionRead } } = useApp();
  const router = useRouter();
  const request = useMailboxRequest(petId);
  const active = useRef<AbortController | null>(null);
  const noteInput = useRef<HTMLTextAreaElement>(null);
  const [submit, setSubmit] = useState(() => createPostcardSubmission(api, petId));
  const [memory, setMemory] = useState<ComposerMemory>();
  const [explanation, setExplanation] = useState<{ text: string; required: boolean }>();
  const [thirdPartyConsent, setThirdPartyConsent] = useState(false);
  const [overseasTransferConsent, setOverseasTransferConsent] = useState(false);
  const [adultConfirmed, setAdultConfirmed] = useState(false);
  const thirdPartyNoticeId = useId();
  const thirdPartyRefusalId = useId();
  const overseasTransferNoticeId = useId();
  const overseasTransferRefusalId = useId();
  const adultConfirmationNoticeId = useId();
  const [restoring, setRestoring] = useState(retryPostcardId !== null);
  const [drawing, setDrawing] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string>();
  const [conflict, setConflict] = useState<Extract<Submission, { kind: "conflict" }>>();
  const [usageVersion, setUsageVersion] = useState(0);
  const [remainingAfterConflict, setRemainingAfterConflict] = useState<number>();
  const [checkingUsage, setCheckingUsage] = useState(false);
  const hasNote = explanation !== undefined;
  const updateRemaining = useCallback((remaining: number | undefined) => {
    setRemainingAfterConflict(remaining);
    setCheckingUsage(false);
  }, []);

  function refreshUsage() {
    setUsageVersion((version) => version + 1);
  }

  useEffect(() => () => active.current?.abort(), []);
  useEffect(() => {
    if (hasNote && conflict) noteInput.current?.focus();
  }, [hasNote, conflict]);

  useEffect(() => {
    if (retryPostcardId === null) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    void restoreMailboxMemory({ api, diaryRead, questionRead }, petId, retryPostcardId, controller.signal).then((result) => {
      if (!scope.current()) return;
      if (result.kind === "restored") {
        setMemory(result.memory);
        setExplanation(result.note === undefined ? undefined : { text: result.note, required: false });
        setThirdPartyConsent(result.thirdPartyConsent);
        setOverseasTransferConsent(result.overseasTransferConsent);
        // The new screen asks for explicit confirmation of its displayed age threshold.
      } else {
        setMemory(result);
      }
      setRestoring(false);
    }, (cause: unknown) => {
      const message = scope.error(mailboxRequestFailure(cause, "다시 만들 원본 기록을 불러오지 못했어요."));
      if (message !== undefined) setError(message);
      if (scope.current()) setRestoring(false);
    });
    return () => controller.abort();
  }, [api, diaryRead, petId, questionRead, request, retryPostcardId]);

  async function draw() {
    if (active.current || restoring) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    active.current = controller;
    setDrawing(true);
    setThirdPartyConsent(false);
    setOverseasTransferConsent(false);
    setAdultConfirmed(false);
    setMemory(undefined);
    setExplanation(undefined);
    setError(undefined);
    setConflict(undefined);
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
  const draft = {
    source, thirdPartyConsent, overseasTransferConsent, adultConfirmed,
    note: explanation?.text, noteRequired: explanation?.required, remainingAfterConflict,
  };
  const hasConsent = adultConfirmed && thirdPartyConsent && overseasTransferConsent;
  const canSubmit = canRequestPostcard(draft) || (retryPostcardId === null && !source && hasConsent
    && canRetryPostcardRequest(remainingAfterConflict) && memory?.kind !== "empty");
  const canRetry = canRetryPostcardRequest(remainingAfterConflict);
  const drawLabel = memory?.kind === "missing" ? memory.action : source ? "다시 뽑기" : "기억 뽑기";
  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (active.current || restoring || !canSubmit) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    active.current = controller;
    setSubmitting(true);
    const motion = showEnvelopeOpening(controller.signal);
    setError(undefined);
    setConflict(undefined);
    try {
      const chosen = source ? memory : await drawMailboxMemory({ api, member, diaryRead }, petId, controller.signal);
      if (!scope.current()) return;
      setMemory(chosen);
      if (chosen?.kind !== "memory") return;
      const pending = submit({ ...draft, source: chosen.source }, () => {
        if (!scope.current()) return;
        setRemainingAfterConflict(undefined);
        refreshUsage();
      });
      if (!pending) return;
      const outcome = await pending;
      if (outcome.kind === "accepted") {
        await motion;
        if (scope.current()) {
          setSubmit(() => createPostcardSubmission(api, petId));
          setMemory(undefined);
          setExplanation(undefined);
          setAdultConfirmed(false);
          setThirdPartyConsent(false);
          setOverseasTransferConsent(false);
          router.push(outcome.href);
        }
        return;
      }
      if (scope.current()) setConflict(outcome);
    } catch (cause) {
      const message = scope.error(mailboxRequestFailure(cause, "엽서를 요청하지 못했어요."));
      if (message !== undefined) setError(message);
    } finally {
      active.current = null;
      if (scope.current()) setSubmitting(false);
      controller.abort();
    }
  }

  const garden = `/pets/${petId}/garden`;
  return <MailboxOpening archiveHref={`${garden}/mailbox`} gardenHref={garden} opening={submitting}>
    {!submitting && <>
      <h1>소중한 기억을 담은 편지가 도착했어요.</h1>
      <p>함께했던 순간 중 하나를 골라 한 장의 엽서에 담아요.</p>
    </>}
    <div hidden={submitting}><MailboxUsage key={usageVersion} petId={petId} api={api} onRemaining={usageVersion > 0 ? updateRemaining : undefined} /></div>
    {submitting ? <MailboxWaiting>함께했던 순간을 찾고 있어요.</MailboxWaiting> : <>
    <form onSubmit={generate} className={openingStyles.form}>
      {(restoring || drawing || memory) && <section>
          <h2>기억 뽑기</h2>

          {(retryPostcardId !== null || conflict) && <button className="button secondary full" type="button" disabled={restoring || drawing || submitting} onClick={() => void draw()}>
            <Icon name="shuffle" size={18} />
            {drawing ? "기억을 뽑는 중…" : drawLabel}
          </button>}
          <div aria-live="polite">
            <LifeStatus loading={restoring} error={memory?.kind === "missing" ? memory.message : undefined} />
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
        </section>}
        <section>
          {explanation && <label>
            추가 설명
            <textarea ref={noteInput} value={explanation.text} maxLength={postcardNoteLimit} required={explanation.required} disabled={submitting}
              onChange={(event) => setExplanation({ ...explanation, text: event.target.value })} />
          </label>}
          <details>
          <summary>AI 이미지 생성에 쓰이는 데이터와 개인정보 안내</summary>
          <p id={thirdPartyNoticeId}>
            <strong>제공받는 자 · {postcardThirdPartyConsentNotice.recipients.join(", ")}</strong><br />
            <strong>이용 목적 · {postcardThirdPartyConsentNotice.purpose}</strong><br />
            {postcardThirdPartyConsentNotice.abuseMonitoring}<br />
            제공 항목 · {postcardThirdPartyConsentNotice.items}<br />
            <strong>보유·이용 기간 · {postcardThirdPartyConsentNotice.retention}</strong>
          </p>
          <p id={thirdPartyRefusalId}>{postcardThirdPartyConsentNotice.refusal}</p>
          <p id={overseasTransferNoticeId}>
            이전 항목 · {postcardOverseasTransferConsentNotice.items}<br />
            이전 국가 · {postcardOverseasTransferConsentNotice.countries}<br />
            {postcardOverseasTransferConsentNotice.locationExplanation}{" "}
            <a className="text-link" href={postcardOverseasTransferConsentNotice.locationsUrl} target="_blank" rel="noopener noreferrer">Google 데이터센터 위치</a><br />
            이전 시기와 방법 · {postcardOverseasTransferConsentNotice.timingAndMethod}<br />
            <strong>이전받는 자 · {postcardOverseasTransferConsentNotice.recipients.join(", ")}</strong><br />
            연락처 · {postcardOverseasTransferConsentNotice.contact}<br />
            <strong>이용 목적 · {postcardOverseasTransferConsentNotice.purpose}</strong><br />
            <strong>보유·이용 기간 · {postcardOverseasTransferConsentNotice.retention}</strong>
          </p>
          <p id={overseasTransferRefusalId}>{postcardOverseasTransferConsentNotice.refusal}</p>
          </details>
          <p>AI가 실제 기록을 바탕으로 재구성한 그림은 실제 모습과 다를 수 있어요.</p>
          <label>
            <input type="checkbox" checked={adultConfirmed} disabled={restoring || drawing}
              aria-describedby={adultConfirmationNoticeId} onChange={(event) => setAdultConfirmed(event.target.checked)} />
            <span>본인은 만 19세 이상입니다. (필수)</span>
          </label>
          <span id={adultConfirmationNoticeId} className="sr-only">편지를 열려면 연령 확인이 필요해요.</span>
          <label>
            <input type="checkbox" checked={thirdPartyConsent} disabled={restoring || drawing}
              aria-describedby={`${thirdPartyNoticeId} ${thirdPartyRefusalId}`} onChange={(event) => setThirdPartyConsent(event.target.checked)} />
            <span>기록을 활용한 AI 이미지 생성 및 개인정보 제3자 제공에 동의해요. (필수)</span>
          </label>
          <label>
            <input type="checkbox" checked={overseasTransferConsent} disabled={restoring || drawing}
              aria-describedby={`${overseasTransferNoticeId} ${overseasTransferRefusalId}`} onChange={(event) => setOverseasTransferConsent(event.target.checked)} />
            <span>개인정보 국외 이전에 동의해요. (필수)</span>
          </label>
          <button className="button primary full" type="submit" disabled={restoring || drawing || submitting || !canSubmit}>
            <Icon name="mail" size={17} />
            편지 열기
          </button>
          <LifeStatus error={conflict?.message ?? error} />
          {!canRetry && <button className="button secondary" type="button" disabled={checkingUsage} onClick={() => {
            setCheckingUsage(true);
            refreshUsage();
          }}>남은 횟수 다시 확인</button>}
          {conflict && canRetry && <div className={lifeStyles.inlineActions}>
            <button className="button secondary" type="button" onClick={() => void draw()}>{conflict.redrawLabel}</button>
            <button className="button secondary" type="button" onClick={() => {
              setExplanation((current) => ({ text: current?.text ?? "", required: true }));
              noteInput.current?.focus();
            }}>{conflict.noteLabel}</button>
          </div>}
        </section>
    </form>
    </>}
  </MailboxOpening>;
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

  return <div className={openingStyles.archive} data-mode="GARDEN">
    <CollectionHeading title="엽서 보관함" body="한 장씩 받아 모은 기억을 다시 펼쳐봐요.">
      <RecordActionLink icon="mail" href={composePath}>새 편지 열기</RecordActionLink>
    </CollectionHeading>
    <MailboxUsage petId={petId} api={api} />
    <section aria-label="받은 엽서">
      {page && (page.items.length ? <div className={lifeStyles.threeGrid}>
        {page.items.map((card) => (
          <Link className={`${lifeStyles.postcardCard} ${openingStyles.archiveCard}`} key={card.postcardId} href={`${mailboxPath}?postcardId=${card.postcardId}`}>
            <section>
              <span className={openingStyles.archiveStamp} aria-hidden="true"><Icon name="paw" size={18} /></span>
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
  </div>;
}
