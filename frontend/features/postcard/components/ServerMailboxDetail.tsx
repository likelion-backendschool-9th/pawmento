import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import openingStyles from "./MailboxOpening.module.css";
import { useApp } from "@/app/AppProvider";
import { MailboxWaiting } from "./MailboxOpening";
import { CollectionHeading } from "@/components/CollectionHeading";
import { Icon } from "@/components/Icon";
import { registrationDate } from "@/lib/date";
import type { ServerPet } from "../../pet/types/ServerPet";
import { LifeStatus, lifeStyles } from "../../shell/components/LifeUi";
import { getPostcardImage, mailboxRequestFailure, mailboxUsageFailure, removeConfirmedPostcard, type PostcardApi, type ServerPostcard } from "../api/postcardApi";
import { useMailboxQuery, useMailboxRequest } from "../hooks/useMailboxRequest";
import { savePostcardHtml, serverPostcardHtml } from "../utils/downloadPostcard";
import { mailboxDetailView, watchPostcard } from "../utils/mailboxDetail";
import { loadMailboxUsage } from "../utils/mailboxView";
import { PostcardPaperLayout } from "./PostcardPaper";

const originalFailure = (cause: unknown) => mailboxRequestFailure(cause, "원본 기록을 불러오지 못했어요.");
const imageError = "엽서 그림을 불러오지 못했어요.";

export function MailboxUsage({ petId, api, compact = false, onRemaining }: {
  petId: string;
  api: PostcardApi;
  compact?: boolean;
  onRemaining?: (remainingToday: number | undefined) => void;
}) {
  const load = useCallback((signal: AbortSignal) => loadMailboxUsage("mailbox", petId, api, signal), [api, petId]);
  const result = useMailboxQuery(petId, load, mailboxUsageFailure);
  useEffect(() => {
    if (result) onRemaining?.("data" in result ? result.data.remainingToday : undefined);
  }, [onRemaining, result]);
  if (!result || "error" in result) return <LifeStatus loading={!result} error={result?.error} />;

  const { showBeta, remainingToday, dailyLimit, remainingLabel, limitNotice } = result.data;
  if (compact) return <>
    <div className={openingStyles.usageCount} role="status">
      {showBeta && <span className="badge">베타</span>}
      <strong><span>오늘 남은 횟수</span> {remainingToday} / {dailyLimit}</strong>
    </div>
    <small className={openingStyles.usageNotice}>{limitNotice}</small>
  </>;
  return <div className={lifeStyles.toolbar} role="status">
    {showBeta && <span className="badge">베타</span>}
    <strong>{remainingLabel}</strong>
    <small>{limitNotice}</small>
  </div>;
}

export function ServerMailboxDetail({ pet, api, postcardId, mailboxPath, composePath, onRemoved }: {
  pet: ServerPet;
  api: PostcardApi;
  postcardId: string;
  mailboxPath: string;
  composePath: string;
  onRemoved: (postcardId: number) => void;
}) {
  const justOpened = useSearchParams().get("opened") === "1";
  const petId = pet.id;
  const request = useMailboxRequest(petId);
  const [result, setResult] = useState<{ card: ServerPostcard } | { error: string; retryLabel: string }>();
  const [attempt, setAttempt] = useState(0);
  const [usageVersion, setUsageVersion] = useState(0);
  const deletion = useRef<AbortController | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<string>();

  useEffect(() => () => deletion.current?.abort(), []);

  useEffect(() => {
    const controller = new AbortController();
    const scope = request(controller.signal);
    watchPostcard({
      load: (signal) => api.get(petId, postcardId, signal),
      signal: controller.signal,
      current: scope.current,
      onCard: (card) => setResult({ card }),
      onFailure: (failure) => {
        const error = scope.error(failure);
        if (error !== undefined && failure.kind === "message") setResult({ error, retryLabel: failure.retryLabel });
      },
      refreshUsage: () => setUsageVersion((version) => version + 1),
    });
    return () => controller.abort();
  }, [api, attempt, petId, postcardId, request]);

  async function remove(card: ServerPostcard) {
    if (deletion.current) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    const confirmed = window.confirm("이 엽서를 삭제할까요?");
    if (confirmed) {
      deletion.current = controller;
      setDeleting(true);
      setDeleteError(undefined);
    }

    try {
      const removed = await removeConfirmedPostcard(api, petId, card.postcardId, confirmed);
      if (removed && scope.current()) {
        onRemoved(card.postcardId);
        return;
      }
    } catch (cause) {
      const error = scope.error(mailboxRequestFailure(cause, "엽서를 삭제하지 못했어요."));
      if (error !== undefined) setDeleteError(error);
    }

    if (confirmed) {
      deletion.current = null;
      if (scope.current()) setDeleting(false);
    }
  }

  const card = result && "card" in result ? result.card : undefined;
  const detail = card ? mailboxDetailView(card, composePath) : undefined;
  const lookupError = result && "error" in result ? result : undefined;

  return <div className={justOpened ? `${lifeStyles.reading} ${openingStyles.result}` : lifeStyles.reading}>
    {justOpened ? <div className={openingStyles.resultHeader}>
      <h1>{detail?.kind === "COMPLETED" ? "도착한 엽서" : detail?.kind === "FAILED" || lookupError ? "엽서 확인" : "기억을 엽서에 담는 중"}</h1>
      <Link className="text-link" href={mailboxPath} replace>엽서 앨범</Link>
    </div> : <>
    <Link className="text-link" href={mailboxPath} replace>← 보관함으로</Link>
    <CollectionHeading title={card?.title || "엽서 상세"} />
    </>}
    <MailboxUsage key={usageVersion} petId={petId} api={api} />
    {card && detail ? <>
      <div role="status"><span className="badge">{detail.label}</span></div>
      {detail.kind === "PROCESSING" && <MailboxWaiting>소중한 기억을 한 장의 엽서에 담고 있어요.</MailboxWaiting>}
      {detail.kind === "COMPLETED" && <div className={justOpened ? openingStyles.revealCard : undefined}><CompletedPostcard key={detail.card.imageUrl} card={detail.card} pet={pet} imageAlt={detail.imageAlt} /></div>}
      {detail.kind === "FAILED" && <div className={lifeStyles.panel}>
        <LifeStatus error={detail.message} />
        <Link className="button primary" href={detail.recreate.href}>{detail.recreate.label}</Link>
      </div>}
      <div className={lifeStyles.inlineActions}>
        <button className="text-link danger" type="button" disabled={deleting} onClick={() => void remove(card)}>
          {deleting ? "엽서 삭제 중…" : "엽서 삭제"}
        </button>
      </div>
      <LifeStatus error={deleteError} />
    </> : <>
      {justOpened && !result ? <MailboxWaiting>편지 속 엽서를 확인하고 있어요.</MailboxWaiting> : <LifeStatus loading={!result} error={lookupError?.error} />}
      {lookupError && <button className="button secondary" type="button" onClick={() => {
        setResult(undefined);
        setAttempt((value) => value + 1);
      }}>{lookupError.retryLabel}</button>}
    </>}
  </div>;
}

function CompletedPostcard({ card, pet, imageAlt }: { card: ServerPostcard; pet: ServerPet; imageAlt: string }) {
  const request = useMailboxRequest(pet.id);
  const { dependencies: { diaryRead, questionRead } } = useApp();
  const loadRecordedDate = useCallback(async (signal: AbortSignal) => {
    const id = String(card.source.id);
    if (card.source.kind === "DIARY") return (await diaryRead.get(pet.id, id)).recordedDate;
    return (await questionRead.answer(pet.id, id, signal)).answeredDate;
  }, [card.source.id, card.source.kind, diaryRead, pet.id, questionRead]);
  const original = useMailboxQuery(pet.id, loadRecordedDate, originalFailure);
  const originalDate = original && "data" in original ? original.data : undefined;
  const originalHref = `/pets/${pet.id}/${card.source.kind === "DIARY" ? "diary" : "questions/answers"}/${card.source.id}`;
  const sourceAction = originalDate ? <Link className="text-link" href={originalHref}>원본 기록 보기</Link> : undefined;
  const downloadRequest = useRef<AbortController | null>(null);
  const [image, setImage] = useState<{ url: string; blob: Blob } | { error: string }>();
  const [downloading, setDownloading] = useState(false);
  const [downloadError, setDownloadError] = useState<string>();
  const { imageUrl } = card;

  useEffect(() => () => downloadRequest.current?.abort(), []);

  useEffect(() => {
    if (!imageUrl) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;
    let objectUrl: string | undefined;

    void getPostcardImage(imageUrl, controller.signal).then((blob) => {
      if (!scope.current()) return;
      objectUrl = URL.createObjectURL(blob);
      setImage({ url: objectUrl, blob });
    }).catch((cause: unknown) => {
      const error = scope.error(mailboxRequestFailure(cause, imageError));
      if (error !== undefined) setImage({ error });
    });
    return () => {
      controller.abort();
      if (objectUrl !== undefined) URL.revokeObjectURL(objectUrl);
    };
  }, [imageUrl, request]);

  const artwork = image && "url" in image ? image : undefined;
  const error = image && "error" in image ? image.error : undefined;
  const createdDate = registrationDate(card.createdAt);
  const date = (originalDate ?? createdDate).slice(0, 10);

  async function download() {
    if (!artwork || !original || downloadRequest.current) return;
    const controller = new AbortController();
    const scope = request(controller.signal);
    if (!scope.current()) return;

    downloadRequest.current = controller;
    setDownloading(true);
    setDownloadError(undefined);
    try {
      const html = await serverPostcardHtml(
        { title: card.title, text: card.text, date }, pet.name, artwork.blob, controller.signal,
      );
      if (scope.current()) savePostcardHtml(card.postcardId, html);
    } catch (cause) {
      const error = scope.error(mailboxRequestFailure(cause, "엽서를 내려받지 못했어요."));
      if (error !== undefined) setDownloadError(error);
    } finally {
      downloadRequest.current = null;
      if (scope.current()) setDownloading(false);
    }
  }

  return <>
    <PostcardPaperLayout
      card={{ ...card, createdAt: createdDate }}
      petName={pet.name}
      illustrated
      aiGenerated
      recordedDate={originalDate}
      sourceAction={sourceAction}
      imageUrl={artwork?.url}
      imageAlt={imageAlt}
      artworkStatus={<LifeStatus loading={imageUrl !== null && !image} error={imageUrl === null ? imageError : error} />}
    />
    {artwork && <div className={lifeStyles.inlineActions}>
      <button className="button primary" type="button" disabled={!original || downloading} onClick={() => void download()}>
        <Icon name="download" size={16} />
        {downloading ? "엽서 파일 준비 중…" : "엽서 저장하기"}
      </button>
      <a className="button secondary" href={artwork.url} download={`PawMento-${card.postcardId}.${artwork.blob.type === "image/webp" ? "webp" : artwork.blob.type === "image/jpeg" ? "jpg" : "png"}`}>
        <Icon name="download" size={16} />이미지 다운로드
      </a>
      {sourceAction}
      <Link className="text-link" href={`/pets/${pet.id}/garden`}>정원으로 돌아가기</Link>
    </div>}
    <LifeStatus error={downloadError} />
  </>;
}
