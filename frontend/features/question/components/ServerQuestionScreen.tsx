"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { QuestionHeading } from "./QuestionHeading";
import { useQuestionQuery } from "../hooks/useQuestionQuery";
import { questionReadRoute } from "../api/questionReadApi";
import { renderQuestion } from "../utils/renderQuestion";
import type { ServerPet } from "../../pet/types/ServerPet";
import type { ServerAnswer, PromptSummary, QuestionMode } from "../types/QuestionRead";
import { QuestionAttachment } from "./QuestionAttachment";
import s from "./QuestionHistory.module.css";
import today from "./TodayQuestion.module.css";
import layout from "./ServerQuestion.module.css";

type Route = NonNullable<ReturnType<typeof questionReadRoute>>;
export function ServerQuestionScreen({ pet, route }: { pet: ServerPet; route: Route }) {
  return <div className={layout.screen}>
    {route.kind === "current" ? <Current pet={pet} /> : route.kind === "history" ? <History pet={pet} /> : route.kind === "prompt" ? <Prompt pet={pet} id={route.id} /> : <Answer pet={pet} id={route.id} />}
  </div>;
}
function Status({ error, retry }: { error?: string; retry: () => void }) {
  return <div className={today.status} role={error ? "alert" : "status"}>
    <p>{error === "NOT_FOUND" ? "질문이나 답변을 찾을 수 없어요." : error ? "질문을 불러오지 못했어요." : "이야기를 불러오고 있어요…"}</p>
    {error && <button type="button" className="button secondary" onClick={retry}>다시 불러오기</button>}
  </div>;
}
function Current({ pet }: { pet: ServerPet }) {
  const { dependencies } = useApp();
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.current(pet.id, pet.mode, signal), [dependencies.questionRead, pet.id, pet.mode]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:current`, load);
  return <>
    <QuestionHeading title="오늘의 질문" body="작은 순간을 나의 시선으로 남겨요."><Link className="button secondary" href={`/pets/${pet.id}/questions/history`}>이전 질문</Link></QuestionHeading>
    <ArchiveNavigation petId={pet.id} active="questions" />
    {result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : result.data.prompt ? <section className={today.card}>
      <div className={today.question}><div className={today.meta}><span className={today.number}>#{result.data.prompt.sequence}</span><span>{pet.mode === "GARDEN" ? "기억을 꺼내는 질문" : "오늘을 담는 질문"}</span></div>
        <h2>{renderQuestion(pet.name, result.data.prompt.question)}</h2><p>답변을 남길 때까지 이 질문은 그대로 기다려요.</p></div>
      <p className={today.note}>답변 작성 기능을 연결하고 있어요.</p>
    </section> : <div className={today.status} role="status"><p>아직 준비된 질문이 없어요.</p><button type="button" className="button secondary" onClick={result.retry}>다시 확인</button></div>}
  </>;
}
function Pagination({ page, total, change }: { page: number; total: number; change: (value: number) => void }) {
  return total > 1 || page > 0 ? <nav className={s.footer} aria-label="질문 페이지">
    <button className="button secondary" type="button" disabled={page === 0} onClick={() => change(page - 1)}>이전</button>
    <span>{page >= total ? "목록이 변경됐어요" : `${page + 1} / ${total}`}</span>
    <button className="button secondary" type="button" disabled={page + 1 >= total} onClick={() => change(page + 1)}>다음</button>
  </nav> : null;
}
function History({ pet }: { pet: ServerPet }) {
  const router = useRouter();
  const search = useSearchParams();
  const requestedMode = search.get("mode");
  const mode: QuestionMode = pet.mode === "ACTIVE" ? "ACTIVE" : requestedMode === "ACTIVE" ? "ACTIVE" : "GARDEN";
  const setMode = (next: QuestionMode) => router.replace(`/pets/${pet.id}/questions/history?mode=${next}`, { scroll: false });
  return <>
    <QuestionHeading title="이전 질문" body="우리 가족이 남긴 서로 다른 시선을 만나요."><Link className="button secondary" href={`/pets/${pet.id}/questions`}>오늘의 질문</Link></QuestionHeading>
    <ArchiveNavigation petId={pet.id} active="questions" />
    {pet.mode === "GARDEN" && <div className={layout.modeFilter} role="group" aria-label="질문 모드 선택">
      <button type="button" aria-pressed={mode === "ACTIVE"} onClick={() => setMode("ACTIVE")}>일상 질문</button>
      <button type="button" aria-pressed={mode === "GARDEN"} onClick={() => setMode("GARDEN")}>기억 질문</button>
    </div>}
    <HistoryPage key={mode} pet={pet} mode={mode} />
  </>;
}
function HistoryPage({ pet, mode }: { pet: ServerPet; mode: QuestionMode }) {
  const { dependencies } = useApp();
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.prompts(pet.id, mode, page, signal), [dependencies.questionRead, pet.id, mode, page]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:history:${mode}:${page}`, load);
  return result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : <>
    {result.data.totalElements === 0 ? <p className={s.unanswered}>아직 이 모드에 남겨진 질문이 없어요.</p> : !result.data.items.length && <p className={s.unanswered}>질문 목록이 변경됐어요. 이전 페이지를 확인해 주세요.</p>}
    <div className={s.answers}>{result.data.items.map(p => <HistoryCard key={p.promptId} pet={pet} prompt={p} />)}</div>
    <Pagination page={page} total={result.data.totalPages} change={setPage} />
  </>;
}
function HistoryCard({ pet, prompt }: { pet: ServerPet; prompt: PromptSummary }) {
  return <article className={s.card}>
    <Link className={s.preview} href={`/pets/${pet.id}/questions/prompts/${prompt.promptId}`}><span className={s.number}>#{prompt.sequence}</span> <span className={s.badge}>{prompt.completedAt === null ? "진행 중" : "답변을 나눈 질문"}</span><h3>{renderQuestion(pet.name, prompt.question)}</h3></Link>
    {prompt.myAnswerId ? <Preview pet={pet} prompt={prompt} /> : <p className={s.unanswered}>아직 내가 남긴 답변이 없어요.</p>}
    <div className={s.footer}><span>가족의 답변 {prompt.answerCount}</span><Link href={`/pets/${pet.id}/questions/prompts/${prompt.promptId}`}>함께 보기</Link></div>
  </article>;
}
function Preview({ pet, prompt }: { pet: ServerPet; prompt: PromptSummary }) {
  const { dependencies, account } = useApp();
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.preview(pet.id, prompt, account!.id, signal), [dependencies.questionRead, pet.id, prompt, account]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:preview:${prompt.promptId}:${prompt.myAnswerId}`, load);
  return result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : <div className={s.myAnswer}><span className={s.badge}>나의 답변</span><p>{result.data.content}</p><time>{result.data.answeredDate}</time></div>;
}
function Prompt({ pet, id }: { pet: ServerPet; id: string }) {
  const { dependencies } = useApp();
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.prompt(pet.id, id, page, signal), [dependencies.questionRead, pet.id, id, page]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:prompt:${id}:${page}`, load);
  return <><Link className="text-link" href={`/pets/${pet.id}/questions/history${pet.mode === "GARDEN" && result.data ? `?mode=${result.data.prompt.mode}` : ""}`}>← 이전 질문</Link>
    {result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : <>
      <header className={s.questionHeading}><span className={s.number}>#{result.data.prompt.sequence}</span> <span className={s.badge}>{result.data.prompt.completedAt === null ? "진행 중" : "답변을 나눈 질문"}</span><h1>{renderQuestion(pet.name, result.data.prompt.question)}</h1></header>
      <div className={s.familyHeading}><h2>우리 가족의 답변 <span>{result.data.answers.totalElements}</span></h2></div>
      {result.data.answers.totalElements === 0 ? <p className={s.unanswered}>아직 남겨진 답변이 없어요.</p> : !result.data.answers.items.length && <p className={s.unanswered}>답변 목록이 변경됐어요. 이전 페이지를 확인해 주세요.</p>}
      <div className={s.answers}>{result.data.answers.items.map(a => <AnswerCard key={a.answerId} pet={pet} answer={a} link />)}</div>
      <Pagination page={page} total={result.data.answers.totalPages} change={setPage} />
    </>}
  </>;
}
function Answer({ pet, id }: { pet: ServerPet; id: string }) {
  const { dependencies } = useApp();
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.answer(pet.id, id, signal), [dependencies.questionRead, pet.id, id]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:answer:${id}`, load);
  return result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : <>
    <Link className="text-link" href={`/pets/${pet.id}/questions/prompts/${result.data.promptId}`}>← 가족의 답변</Link>
    <header className={s.questionHeading}><h1>{renderQuestion(pet.name, result.data.question)}</h1></header>
    <AnswerCard pet={pet} answer={result.data} />
  </>;
}
function AnswerCard({ pet, answer, link }: { pet: ServerPet; answer: ServerAnswer; link?: boolean }) {
  const { account } = useApp();
  return <article className={s.card} aria-label={`${answer.author.displayName}의 답변`}>
    <div className={s.author}><span className={s.avatar} data-mine={answer.author.memberId === account?.id}>{Array.from(answer.author.displayName)[0]}</span><div><strong>{answer.author.displayName}{answer.author.memberId === account?.id && <span className={s.me}>나</span>}</strong><time>{answer.answeredDate}</time></div></div>
    <p className={s.answerBody}>{answer.content}</p>
    {answer.attachments.map((file, index) => <QuestionAttachment key={`${answer.answerId}:${file.assetId}`} file={file} index={index} />)}
    {link && <Link className={s.detailLink} href={`/pets/${pet.id}/questions/answers/${answer.answerId}`}>답변 자세히 보기</Link>}
  </article>;
}
