"use client";
import type { JournalItem } from "@/features/diary/types/JournalItem";
import { journalItems } from "@/features/diary/utils/journalItems";

import Link from "next/link";
import { RecordActionLink } from "@/components/RecordAction";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import {
  drawJournalItem,
} from "@/features/postcard/utils/postcardScenes";
import type { Pet } from "@/features/pet/types/Pet";
import type { Postcard } from "@/features/postcard/types/Postcard";
import { MailboxOpening, MailboxWaiting, showEnvelopeOpening } from "./MailboxOpening";
import openingStyles from "./MailboxOpening.module.css";
import { PostcardPaper } from "./PostcardPaper";
import { downloadPostcard } from "../utils/downloadPostcard";
import { useLife } from "@/features/shell/hooks/useLife";
import {
  LifeHeading,
  LifeStatus,
  LifeEmpty,
  DemoNote,
  lifeStyles as s,
} from "@/features/shell/components/LifeUi";
export function MailboxScreen({
  pet,
  segments = [],
}: {
  pet: Pet;
  segments?: string[];
}) {
  const life = useLife();
  const [tab, setTab] = useState("all");
  if (pet.mode !== "GARDEN")
    return (
      <LifeEmpty
        title="우체통은 정원에서 이용해요"
        body="반려동물 관리에서 이 아이의 모드를 정원으로 변경할 수 있어요."
        href="/pets"
        action="반려동물 관리로"
      />
    );
  if (!life.state) return <LifeStatus loading error={life.error} />;
  if (segments[0] === "new") return <PostcardComposer pet={pet} />;
  if (segments[0]) {
    const card = life.state.postcards.find(
      (item) =>
        item.id === segments[0] &&
        item.petId === pet.id &&
        item.ownerId === life.actor.id,
    );
    return card ? (
      <PostcardDetail pet={pet} card={card} />
    ) : (
      <LifeEmpty
        title="엽서를 찾을 수 없어요"
        body="내가 만든 엽서만 열어볼 수 있어요."
        href={`/pets/${pet.id}/garden/mailbox`}
        action="우체통으로"
      />
    );
  }
  const cards = life.state.postcards.filter(
    (card) =>
      card.petId === pet.id &&
      card.ownerId === life.actor.id &&
      (tab !== "saved" || card.saved),
  );
  return (
    <>
      <LifeHeading
        label="PAWMENTO"
        title="엽서 보관함"
        body="한 장씩 받아 모은 기억을 다시 펼쳐봐요."
      >
        <RecordActionLink icon="mail"
          href={`/pets/${pet.id}/garden/mailbox/new`}
        >
          새 편지 열기
        </RecordActionLink>
      </LifeHeading>
      <DemoNote>
        기록을 랜덤으로 뽑아 새 엽서 그림을 만드는 흐름의 데모예요. 실제 AI 호출
        없이 공원·바닷가·낮잠 샘플 그림을 보여주며, 반려견의 외형을 실시간으로
        반영하지는 않습니다.
      </DemoNote>
      <div className={s.tabs}>
        <button
          className={tab === "all" ? s.selected : ""}
          onClick={() => setTab("all")}
        >
          내가 만든 엽서
        </button>
        <button
          className={tab === "saved" ? s.selected : ""}
          onClick={() => setTab("saved")}
        >
          보관함
        </button>
        <span>{cards.length}장의 엽서</span>
      </div>
      {cards.length ? (
        <div className={s.threeGrid}>
          {cards.map((card) => (
            <Link
              className={s.postcardCard}
              key={card.id}
              href={`/pets/${pet.id}/garden/mailbox/${card.id}`}
            >
              <div>
                {card.imageUrl ? (
                  <Photo src={card.imageUrl} alt={card.title} />
                ) : (
                  <span className={s.postcardPlaceholder}>
                    <Icon name="mail" size={42} />
                  </span>
                )}
              </div>
              <section>
                <span className="badge">
                  {card.status === "PROCESSING"
                    ? "만드는 중"
                    : card.status === "FAILED"
                      ? "다시 시도 필요"
                      : "데모 엽서"}
                </span>
                <h2>{card.title}</h2>
                <p>{card.text || "선택한 기록을 엽서로 엮고 있어요."}</p>
                <small>
                  {card.createdAt.slice(0, 10)}
                  {card.saved ? " · 보관 중" : ""}
                </small>
              </section>
            </Link>
          ))}
        </div>
      ) : (
        <LifeEmpty
          title="조용히 기다리는 우체통"
          body="기억하고 싶은 기록을 골라 첫 엽서를 만들어보세요."
          href={`/pets/${pet.id}/garden/mailbox/new`}
          action="데모 엽서 만들기"
          actionIcon="mail"
        />
      )}
    </>
  );
}
function PostcardComposer({ pet }: { pet: Pet }) {
  const life = useLife();
  const router = useRouter();
  const [selected, setSelected] = useState<JournalItem>();
  const [consent, setConsent] = useState(false);
  const [adultConfirmed, setAdultConfirmed] = useState(false);
  const inFlight = useRef<AbortController | null>(null);
  const [opening, setOpening] = useState(false);
  useEffect(() => () => inFlight.current?.abort(), []);
  const garden = `/pets/${pet.id}/garden`;
  const records = journalItems(life.app.state).filter((record) => record.petId === pet.id);

  function draw() {
    setSelected(drawJournalItem(records));
    setConsent(false);
    setAdultConfirmed(false);
  }

  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selected || !consent || !adultConfirmed || life.busy || inFlight.current) return;
    const controller = new AbortController();
    inFlight.current = controller;
    setOpening(true);
    const motion = showEnvelopeOpening(controller.signal);
    try {
      const result = await life.run(() => life.app.dependencies.life.requestPostcard(
        life.actor, pet.id, pet.name, [selected], consent, undefined, pet.photoUrl,
      ));
      if (result) {
        await motion;
        if (!controller.signal.aborted) {
          setSelected(undefined);
          setConsent(false);
          setAdultConfirmed(false);
          router.push(`${garden}/mailbox/${result.id}?opened=1`);
        }
      }
    } finally {
      inFlight.current = null;
      if (!controller.signal.aborted) setOpening(false);
      controller.abort();
    }
  }

  return <MailboxOpening archiveHref={`${garden}/mailbox`} opening={opening}>
    {!opening && <>
      <h2>소중한 기억을 담은 편지가 도착했어요.</h2>
      <p>함께했던 순간 중 하나를 골라 한 장의 엽서에 담아요.</p>
    </>}
    {opening ? <MailboxWaiting>엽서 미리보기를 준비하고 있어요.</MailboxWaiting>
      : records.length === 0 ? <LifeEmpty title="아직 펼쳐 볼 기록이 없어요"
        body="기억을 한 편 남기면 엽서에 담을 수 있어요." href={`/pets/${pet.id}/diary/new`} action="기록 남기기" />
      : <form onSubmit={generate} className={openingStyles.form}>
        <button className="button secondary full" type="button" disabled={life.busy} onClick={draw}>
          <Icon name="shuffle" size={18} />{selected ? "다시 뽑기" : "기억 뽑기"}
        </button>
        {selected && <>
          <div className={s.drawnMemory}>
            {selected.question && <strong>{selected.question}</strong>}
            <p>{selected.body}</p>
            {selected.photoUrl && <div className={s.sourcePhoto}>
              <Photo src={selected.photoUrl} alt="뽑힌 기억의 사진" />
            </div>}
          </div>
          <label><input type="checkbox" checked={adultConfirmed} onChange={(event) => setAdultConfirmed(event.target.checked)} />
            <span>본인은 만 18세 이상입니다. (필수)</span></label>
          <label><input type="checkbox" checked={consent} onChange={(event) => setConsent(event.target.checked)} />
            <span>샘플 엽서 미리보기에 동의해요. (필수)</span></label>
          <button className="button primary full" type="submit" disabled={!consent || !adultConfirmed}>
            <Icon name="mail" size={17} />편지 열기
          </button>
        </>}
        <LifeStatus error={life.error} />
      </form>}
  </MailboxOpening>;
}

function PostcardDetail({ pet, card }: { pet: Pet; card: Postcard }) {
  const life = useLife();
  const router = useRouter();
  const justOpened = useSearchParams().get("opened") === "1";
  const current =
    life.state?.postcards.find((item) => item.id === card.id) ?? card;
  const sources = journalItems(life.app.state).filter(
    (record) =>
      record.petId === pet.id &&
      current.sourceEntries.some(
        (source) => source.kind === record.kind && source.id === record.id,
      ),
  );
  return (
    <div className={justOpened ? `${s.reading} ${openingStyles.result}` : s.reading}>
      {justOpened ? <div className={openingStyles.resultHeader}>
        <h1>도착한 엽서</h1>
        <Link className="text-link" href={`/pets/${pet.id}/garden/mailbox`}>엽서 앨범</Link>
      </div> : <>
      <Link className="text-link" href={`/pets/${pet.id}/garden/mailbox`}>
        ← 기억의 우체통
      </Link>
      <LifeHeading
        label="A LITTLE POSTCARD"
        title={current.title}
        body="우리의 기록에서 꺼낸 작은 이야기."
      />
      </>}
      {current.status === "PROCESSING" ? (
        <div className={s.empty} role="status">
          <progress />
          <h2>엽서를 준비하고 있어요</h2>
          <p>잠시 뒤 이 화면이 자동으로 갱신돼요.</p>
          <button
            className="button secondary"
            disabled={life.busy}
            onClick={() =>
              void life.run(() =>
                life.app.dependencies.life.requestPostcard(
                  life.actor,
                  pet.id,
                  pet.name,
                  sources,
                  true,
                  current.id,
                  current.demoArtwork?.referencePhotoUrl || pet.photoUrl,
                ),
              )
            }
          >
            중단된 데모 생성 다시 시도
          </button>
        </div>
      ) : current.status === "FAILED" ? (
        <div className={s.panel}>
          <p className="error" role="alert">
            {current.error}
          </p>
          <button
            className="button primary"
            disabled={life.busy}
            onClick={() =>
              void life.run(() =>
                life.app.dependencies.life.requestPostcard(
                  life.actor,
                  pet.id,
                  pet.name,
                  sources,
                  true,
                  current.id,
                  current.demoArtwork?.referencePhotoUrl || pet.photoUrl,
                ),
              )
            }
          >
            다시 시도
          </button>
        </div>
      ) : (
        <>
          <div className={justOpened ? openingStyles.revealCard : undefined}><PostcardPaper card={current} petName={pet.name} recordedDate={sources[0]?.recordedDate}
            sourceAction={sources[0] && <Link className="text-link" href={`/pets/${pet.id}/${sources[0].type === "QUESTION_ANSWER" ? "questions/answers" : "diary"}/${sources[0].id}`}>원본 기록 보기</Link>} /></div>
          <div className={s.inlineActions}>
            <button
              className="button secondary"
              onClick={() =>
                void life.run(
                  () =>
                    life.app.dependencies.life.togglePostcard(
                      life.actor,
                      current.id,
                    ),
                  current.saved ? "보관을 해제했어요." : "보관함에 담았어요.",
                )
              }
            >
              <Icon name="bookmark" size={16} />
              {current.saved ? "보관 해제" : "보관함에 담기"}
            </button>
            <button
              className="button primary"
              onClick={() =>
                void life.run(
                  () => downloadPostcard(current, pet.name, sources[0]?.recordedDate),
                  "엽서 파일을 준비했어요.",
                )
              }
            >
              <Icon name="download" size={16} />
              엽서 파일 저장
            </button>
            {current.imageUrl && <a className="button secondary" href={current.imageUrl} download>
              <Icon name="download" size={16} />이미지 다운로드
            </a>}
            <Link className="text-link" href={`/pets/${pet.id}/garden`}>정원으로 돌아가기</Link>
            <button
              className="text-link danger"
              onClick={() => {
                if (confirm("데모 엽서를 삭제할까요? 원본 기록은 유지돼요."))
                  void life.run(async () => {
                    await life.app.dependencies.life.deletePostcard(
                      life.actor,
                      current.id,
                    );
                    router.push(`/pets/${pet.id}/garden/mailbox`);
                  });
              }}
            >
              엽서 삭제
            </button>
          </div>
        </>
      )}
      <LifeStatus error={life.error} />
      <section className={s.panel}>
        <h2>함께 담은 원본 기록</h2>
        {sources.length ? (
          sources.map((record) => (
            <Link
              className={s.sourceLink}
              key={record.id}
              href={`/pets/${pet.id}/${record.type === "QUESTION_ANSWER" ? "questions/answers" : "diary"}/${record.id}`}
            >
              <span>{record.recordedDate}</span>
              <strong>
                {record.question || record.body.slice(0, 60) || "사진 기록"}
              </strong>
              <Icon name="arrow" size={15} />
            </Link>
          ))
        ) : (
          <p className="muted">원본 기록이 삭제되어 링크를 표시할 수 없어요.</p>
        )}
      </section>
    </div>
  );
}
