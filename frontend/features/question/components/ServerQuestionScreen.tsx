"use client";
import Link from "next/link";
import { redirect, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { QuestionHeading } from "./QuestionHeading";
import { useQuestionQuery } from "../hooks/useQuestionQuery";
import { questionReadRoute } from "../api/questionReadApi";
import { renderQuestion } from "../utils/renderQuestion";
import { questionActions } from "../utils/questionWriteView";
import type { ServerPet } from "../../pet/types/ServerPet";
import type { ServerAnswer, PromptSummary, QuestionMode } from "../types/QuestionRead";
import { QuestionAnswerActions } from "./QuestionAnswerActions";
import { QuestionAttachment } from "./QuestionAttachment";
import s from "./QuestionHistory.module.css";
import today from "./TodayQuestion.module.css";
import layout from "./ServerQuestion.module.css";
import { memoryMapArchiveLink } from "@/features/map/utils/memoryMapTabs";

type Route = NonNullable<ReturnType<typeof questionReadRoute>>;
export function ServerQuestionScreen({ pet, route }: { pet: ServerPet; route: Route }) {
  return <div className={layout.screen}>
    {route.kind === "history" ? <History pet={pet} /> : route.kind === "prompt" ? <Prompt pet={pet} id={route.id} /> : <AnswerRedirect pet={pet} id={route.id} />}
  </div>;
}
function Status({ error, retry }: { error?: string; retry: () => void }) {
  return <div className={today.status} role={error ? "alert" : "status"}>
    <p>{error === "NOT_FOUND" ? "질문이나 답변을 찾을 수 없어요." : error ? "질문을 불러오지 못했어요." : "이야기를 불러오고 있어요…"}</p>
    {error && <button type="button" className="button secondary" onClick={retry}>다시 불러오기</button>}
  </div>;
}
function Pagination({ page, total, change, disabled = false }: { page: number; total: number; change: (value: number) => void; disabled?: boolean }) {
  return total > 1 || page > 0 ? <nav className={s.footer} aria-label="질문 페이지">
    <button className="button secondary" type="button" disabled={disabled || page === 0} onClick={() => change(page - 1)}>이전</button>
    <span>{page >= total ? "목록이 변경됐어요" : `${page + 1} / ${total}`}</span>
    <button className="button secondary" type="button" disabled={disabled || page + 1 >= total} onClick={() => change(page + 1)}>다음</button>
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
    <ArchiveNavigation petId={pet.id} active="questions" mapLink={memoryMapArchiveLink(pet.id, pet.mode)} />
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
  const pendingAnswerAction = useRef(false);
  const [answerActionBusy, setAnswerActionBusy] = useState(false);
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.prompt(pet.id, id, page, signal), [dependencies.questionRead, pet.id, id, page]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:prompt:${id}:${page}`, load);
  async function runAnswerAction(action: () => Promise<void>) {
    // 삭제나 결과 확인으로 목록을 다시 읽을 때, 처리 중인 다른 카드가 사라지지 않게 한다.
    if (pendingAnswerAction.current) return;
    pendingAnswerAction.current = true;
    setAnswerActionBusy(true);
    try {
      await action();
    } finally {
      pendingAnswerAction.current = false;
      setAnswerActionBusy(false);
    }
  }
  function changePage(next: number) {
    if (!pendingAnswerAction.current) setPage(next);
  }
  function refreshAfterDelete() {
    if (page > 0 && result.data?.answers.items.length === 1) setPage(page - 1);
    else result.retry();
  }
  return <><Link className="text-link" href={`/pets/${pet.id}/questions/history${pet.mode === "GARDEN" && result.data ? `?mode=${result.data.prompt.mode}` : ""}`}>← 이전 질문</Link>
    {result.error || !result.data ? <Status error={result.error} retry={result.retry} /> : <>
      <header className={s.questionHeading}><span className={s.number}>#{result.data.prompt.sequence}</span> <span className={s.badge}>{result.data.prompt.completedAt === null ? "진행 중" : "답변을 나눈 질문"}</span><h1>{renderQuestion(pet.name, result.data.prompt.question)}</h1></header>
      {result.data.prompt.canAnswer && !result.data.prompt.myAnswerId && result.data.prompt.mode === pet.mode && <Link className="button secondary" href={`/pets/${pet.id}/questions/answers/new?promptId=${id}`}>나도 답변 남기기</Link>}
      <div className={s.familyHeading}><h2>우리 가족의 답변 <span>{result.data.answers.totalElements}</span></h2></div>
      {result.data.answers.totalElements === 0 ? <p className={s.unanswered}>아직 남겨진 답변이 없어요.</p> : !result.data.answers.items.length && <p className={s.unanswered}>답변 목록이 변경됐어요. 이전 페이지를 확인해 주세요.</p>}
      <div className={s.answers}>{result.data.answers.items.map(answer => (
        <AnswerCard key={answer.answerId} pet={pet} answer={answer} disabled={answerActionBusy}
          runAnswerAction={runAnswerAction} onDeleted={refreshAfterDelete} onRefresh={result.retry} />
      ))}</div>
      <Pagination page={page} total={result.data.answers.totalPages} change={changePage} disabled={answerActionBusy} />
    </>}
  </>;
}
function AnswerRedirect({ pet, id }: { pet: ServerPet; id: string }) {
  const { dependencies } = useApp();
  const load = useCallback((signal: AbortSignal) => dependencies.questionRead.answer(pet.id, id, signal), [dependencies.questionRead, pet.id, id]);
  const result = useQuestionQuery(`${pet.id}:${pet.mode}:answer:${id}`, load);
  if (result.data) redirect(`/pets/${pet.id}/questions/prompts/${result.data.promptId}`);
  return <Status error={result.error} retry={result.retry} />;
}
function AnswerCard({ pet, answer, disabled, runAnswerAction, onDeleted, onRefresh }: {
  pet: ServerPet; answer: ServerAnswer; disabled: boolean; runAnswerAction: (action: () => Promise<void>) => Promise<void>;
  onDeleted: () => void; onRefresh: () => void;
}) {
  const { account } = useApp();
  const mine = answer.author.memberId === account?.id;
  const actions = account ? questionActions(account.id, pet, answer) : null;
  return <article className={s.card} aria-label={`${answer.author.displayName}의 답변`}>
    <div className={s.author}><span className={s.avatar} data-mine={mine}>{Array.from(answer.author.displayName)[0]}</span><div><strong>{answer.author.displayName}{mine && <span className={s.me}>나</span>}</strong><time>{answer.answeredDate}</time></div></div>
    <p className={s.answerBody}>{answer.content}</p>
    {answer.attachments.map((file, index) => <QuestionAttachment key={`${answer.answerId}:${file.assetId}`} file={file} index={index} />)}
    {(actions?.edit || actions?.delete) && (
      <QuestionAnswerActions key={answer.version} pet={pet} answer={answer} actions={actions} disabled={disabled}
        runAnswerAction={runAnswerAction} onDeleted={onDeleted} onRefresh={onRefresh} />
    )}
  </article>;
}
