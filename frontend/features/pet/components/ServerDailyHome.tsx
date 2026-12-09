"use client";
import Link from "next/link";
import { useEffect, useState, useSyncExternalStore } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { AttachmentPhoto } from "@/components/PhotoAttachmentCarousel";
import { LifeEmpty } from "@/features/shell/components/LifeUi";
import { renderQuestion } from "@/features/question/utils/renderQuestion";
import { createDailyHomeCards } from "../utils/dailyHomeCards";
import type { ServerPet } from "../types/ServerPet";
import { HomeQuestionCard, HomeQuestionPreview } from "./HomeQuestionCard";
import { HomeWalkLinks } from "./HomeWalkLinks";
import g from "./HomeScreen.module.css";

/** 서버 세션 일상 홈의 다이어리 요약·질문 카드(#692-R1~R3). "지난 오늘"과 "문득 꺼내보는 기억"은 두지 않는다(#721 사용자 결정). 카드마다 불러오기·빈 상태·실패를 따로 보인다.
 * 카드 배치·말줄임·빈 상태 문구는 홈 디자인 연결(#626-S8)에서 정한다 */
export function ServerDailyHome({ pet, accountId }: { pet: ServerPet; accountId: string }) {
  const app = useApp();
  const [cards] = useState(() => {
    const { diaryRead, questionRead } = app.dependencies;
    return createDailyHomeCards({
      summary: (petId, signal) => diaryRead.summary(petId, signal),
      currentOnly: (petId, mode, signal) => questionRead.currentOnly(petId, mode, signal),
      myAnswer: (petId, promptId, memberId, signal) => questionRead.myAnswer(petId, promptId, memberId, signal),
    });
  });
  const state = useSyncExternalStore(cards.subscribe, cards.getSnapshot, cards.getSnapshot);
  useEffect(() => { cards.open(accountId, pet.id); }, [cards, accountId, pet.id]);
  useEffect(() => () => cards.close(), [cards]);
  // 이전 아이·계정의 카드 상태는 새 아이에 보이지 않는다
  const current = state.key === `${accountId}:${pet.id}`;
  const summary = current ? state.summary : { status: "loading" as const };
  const question = current ? state.question : { status: "loading" as const };
  const retry = (card: "summary" | "question") => (
    <p className="error" role="alert">
      {card === "summary" ? "기록을 불러오지 못했어요." : "오늘의 질문을 불러오지 못했어요."}{" "}
      <button type="button" className="text-link" onClick={() => cards.retry(card)}>다시 시도</button>
    </p>
  );
  const answer = question.status === "ready" ? question.value.answer : null;
  const unopened = question.status === "ready" && question.value.prompt === null;
  return <>
    {/* 배정 전이면 질문 화면에서 배정한다. 홈은 배정하지 않는다(#692-S4) */}
    <HomeQuestionCard petId={pet.id}
      href={answer ? `/pets/${pet.id}/questions/prompts/${answer.promptId}` : `/pets/${pet.id}/questions`}
      action={answer ? "오늘의 답변 보기" : unopened ? "오늘의 질문 열기" : "오늘의 질문 답하기"}>
      {question.status === "failed" ? retry("question")
        : question.status === "loading" ? <p className="muted" role="status">오늘의 질문을 불러오고 있어요…</p>
        : question.value.prompt === null ? <p>아직 오늘의 질문을 열지 않았어요.</p>
        : <HomeQuestionPreview question={renderQuestion(pet.name, question.value.prompt.question)} answer={answer?.content} />}
    </HomeQuestionCard>
    <HomeWalkLinks petId={pet.id} />
    {summary.status === "failed" && retry("summary")}
    {summary.status === "ready" && summary.value.count === 0 && <LifeEmpty title="아직 쌓인 기억이 없어요" body="첫 기억부터 천천히 담아보세요." href={`/pets/${pet.id}/diary/new`} action="기억 남기기" actionIcon="edit" />}
    {summary.status === "ready" && summary.value.photos.length > 0 && <section className={g.gallery}>
      <div className={g.sectionHeading}>
        <h2>최근 사진</h2>
        <Link href={`/pets/${pet.id}/diary`}>일기 펼쳐보기 <Icon name="chevron" size={14} /></Link>
      </div>
      <div className={g.galleryGrid}>
        {summary.value.photos.map((photo) => <Link className={g.photoPrint} key={photo.diaryId} href={`/pets/${pet.id}/diary/${photo.diaryId}`}>
          <div><AttachmentPhoto src={photo.thumbnailUrl} alt={`${photo.recordedDate}의 추억 사진`} className="" /></div>
          <time dateTime={photo.recordedDate}>{photo.recordedDate.replaceAll("-", ". ")}</time>
          <p>{photo.title || "제목 없는 일기"}</p>
        </Link>)}
      </div>
    </section>}
  </>;
}
