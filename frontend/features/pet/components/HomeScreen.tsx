"use client";
import { birthSelectionLabel } from "../utils/birthDateSelection";
import { journalItems } from "@/features/diary/utils/journalItems";

import Link from "next/link";
import { useApp } from "@/app/AppProvider";
import { today } from "@/lib/date";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import type { Pet } from "../types/Pet";
import { useCurrentQuestion } from "../../question/hooks/useCurrentQuestion";
import { LifeEmpty } from "@/features/shell/components/LifeUi";
import g from "./HomeScreen.module.css";

import { petAge } from "../utils/petAge";
import { HomeWalkLinks } from "./HomeWalkLinks";
import { HomeQuestionCard, HomeQuestionPreview } from "./HomeQuestionCard";
import { GardenSky } from "./GardenSky";

export function HomeScreen({ pet }: { pet: Pet }) {
  const app = useApp();
  if (pet.mode === "GARDEN")
    return <GardenSky key={`${app.account?.id}:${pet.id}`} pet={pet} />;
  return <DailyHome pet={pet} />;
}

function DailyHome({ pet }: { pet: Pet }) {
  const app = useApp();
  const date = today();
  const age = petAge(pet.birthday, date);
  const prompt = useCurrentQuestion(pet.id);
  const records = journalItems(app.state)
    .filter(
      (record) => record.petId === pet.id && record.type !== "QUESTION_ANSWER",
    )
    .sort((a, b) => b.recordedDate.localeCompare(a.recordedDate));
  const answer = journalItems(app.state).find(
    (record) =>
      record.petId === pet.id &&
      record.type === "QUESTION_ANSWER" &&
      record.promptId === prompt.id &&
      record.authorId === app.account?.id,
  );
  const displayQuestion =
    answer?.question ??
    (prompt.text || "오늘의 질문을 준비하고 있어요…");
  const photos = records.filter((record) => record.photoUrl);
  return (
    <div className={g.dailyHome}>
      <section className={g.welcomeCard}>
        <div className={g.welcomeIdentity}>
          <div className={g.welcomePortrait}>
            <Photo src={pet.photoUrl} alt={`${pet.name}의 프로필 사진`} />
          </div>
          <div className={g.welcomeHeading}>
            <h1 className={g.welcomeName} title={pet.name}>{pet.name}</h1>
            <div className={g.welcomeFacts} aria-label="나이와 생일">
              {age ? <>
                <span aria-label={`나이 ${age}`}>{age}</span>
                <span aria-hidden="true">·</span>
                <time dateTime={pet.birthday} aria-label={`생일 ${pet.birthday}`}>{pet.birthday.replaceAll("-", ".")}</time>
              </> : pet.birthDatePreview ? <span>{birthSelectionLabel(pet.birthDatePreview)}</span> : <span>나이·생일 미등록</span>}
            </div>
          </div>
        </div>
      </section>
      <HomeQuestionCard petId={pet.id}
        href={answer ? `/pets/${pet.id}/questions/prompts/${prompt.id}` : `/pets/${pet.id}/questions`}
        action={answer ? "오늘의 답변 보기" : pet.accessRole === "VIEWER" ? "질문 기록 보기" : "오늘의 질문 답하기"}>
        {prompt.error ? (
          <p className="error" role="alert">
            {prompt.error}{" "}
            <button type="button" className="text-link" onClick={prompt.retry}>다시 시도</button>
          </p>
        ) : <HomeQuestionPreview question={displayQuestion} answer={answer?.body} />}
      </HomeQuestionCard>
      <HomeWalkLinks petId={pet.id} />
      {photos.length > 0 && (
        <section className={g.gallery}>
          <div className={g.sectionHeading}>
            <h2>최근 사진</h2>
            <Link href={`/pets/${pet.id}/diary`}>
              일기 펼쳐보기 <Icon name="chevron" size={14} />
            </Link>
          </div>
          <div className={g.galleryGrid}>
            {photos.slice(0, 3).map((record) => (
              <Link
                className={g.photoPrint}
                key={record.id}
                href={`/pets/${pet.id}/${record.type === "QUESTION_ANSWER" ? "questions/answers" : "diary"}/${record.id}`}
              >
                <div>
                  <Photo
                    src={record.photoUrl}
                    alt={`${record.recordedDate}의 추억 사진`}
                  />
                </div>
                <time>{record.recordedDate.replaceAll("-", ". ")}</time>
                <p>
                  {record.kind === "DIARY"
                    ? record.title || "제목 없는 일기"
                    : record.question}
                </p>
              </Link>
            ))}
          </div>
        </section>
      )}
      {records.length === 0 && (
        <LifeEmpty
          title="아직 쌓인 기억이 없어요"
          body="첫 기억부터 천천히 담아보세요."
          href={`/pets/${pet.id}/diary/new`}
          action="기억 남기기"
          actionIcon="edit"
        />
      )}
    </div>
  );
}
