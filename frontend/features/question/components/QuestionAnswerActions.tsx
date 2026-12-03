"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { useApp } from "@/app/AppProvider";
import { useDiaryReadScope } from "../../diary/hooks/DiaryReadContext";
import { classifyDiaryReadFailure } from "../../diary/api/diaryReadApi";
import { questionReadFailure } from "../api/questionReadApi";
import { useQuestionMutation } from "../hooks/useQuestionMutation";
import { questionActions, writeMessage } from "../utils/questionWriteView";
import type { ServerAnswer } from "../types/QuestionRead";
import type { ServerPet } from "../../pet/types/ServerPet";
import styles from "./ServerQuestion.module.css";

export function QuestionAnswerActions({ pet, answer }: { pet: ServerPet; answer: ServerAnswer }) {
  const app = useApp(), router = useRouter(), scope = useDiaryReadScope();
  const actions = questionActions(app.account!.id, pet, answer);
  const mutation = useQuestionMutation(pet.id, pet.mode);
  const [open, setOpen] = useState(false), [message, setMessage] = useState(""), [checking, setChecking] = useState(false);
  const [absent, setAbsent] = useState(false);
  async function remove() {
    setOpen(false);
    await mutation.run(() => app.dependencies.questionWrite.delete(pet.id, answer.answerId, answer.version), () => router.replace(`/pets/${pet.id}/questions/prompts/${answer.promptId}`));
  }
  async function review() {
    if (checking) return;
    setChecking(true); setMessage("");
    try {
      const ticket = scope.begin("question-delete-review"); if (!ticket) return;
      try {
        // 이 화면을 언마운트하지 않고 서버 아이 접근을 다시 확인한다.
        const currentPet = await app.dependencies.accessiblePets.get(pet.id);
        if (!scope.isCurrent(ticket)) return;
        const latest = await app.dependencies.questionRead.answer(pet.id, answer.answerId);
        if (!scope.isCurrent(ticket)) return;
        setMessage("현재 답변은 남아 있어요. 답변을 다시 열어 최신 내용을 확인해 주세요.");
        if (mutation.failure !== "unknown" && currentPet && latest.version === answer.version && questionActions(app.account!.id, currentPet, latest).delete) mutation.clearAfterReview();
      } catch (cause) {
        if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") { scope.reject(ticket, "session-lost"); return; }
        if (cause instanceof ApplicationError && cause.code === "FORBIDDEN") { scope.reject(ticket, "pet-access-lost"); return; }
        if (!scope.reject(ticket, classifyDiaryReadFailure(cause))) return;
        if (questionReadFailure(cause) === "NOT_FOUND") { setAbsent(true); setMessage("현재 이 답변을 찾을 수 없어요. 가족의 답변 목록을 확인해 주세요."); }
        else setMessage("삭제 결과를 확인하지 못했어요. 자동으로 다시 요청하지 않아요.");
      }
    } finally { setChecking(false); }
  }
  if (!actions.edit && !actions.delete) return null;
  return <section className={styles.actions} aria-label="답변 관리">
    {actions.edit && <Link className="button secondary" href={`/pets/${pet.id}/questions/answers/${answer.answerId}/edit`}>답변 다듬기</Link>}
    {actions.delete && <button type="button" className="button secondary" disabled={mutation.busy || !!mutation.failure || checking || absent} onClick={() => setOpen(true)}>{mutation.busy ? "삭제하는 중…" : "답변 삭제"}</button>}
    {open && <DeleteDialog close={() => setOpen(false)} confirm={() => void remove()} />}
    {mutation.failure && <div role="alert"><p>{mutation.failure === "unknown" ? "삭제 결과를 확인하지 못했어요. 자동으로 다시 삭제하지 않고 현재 상태를 확인해 주세요." : writeMessage(mutation.failure)}</p><button type="button" className="button secondary" disabled={checking} onClick={() => void review()}>삭제 결과 확인</button></div>}
    {message && <p role="status">{message}</p>}
    {absent && <Link href={`/pets/${pet.id}/questions/prompts/${answer.promptId}`}>가족의 답변 보기</Link>}
  </section>;
}
function DeleteDialog({ close, confirm }: { close: () => void; confirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { const node = dialog.current, previous = document.activeElement; node?.showModal(); return () => { node?.close(); if (previous instanceof HTMLElement && previous.isConnected) previous.focus(); }; }, []);
  return <dialog ref={dialog} className={styles.confirm} aria-label="답변 삭제 확인" onCancel={event => { event.preventDefault(); close(); }}><h2>이 답변을 지울까요?</h2><p>연결된 사진과 목소리도 이 답변에서 함께 정리돼요.</p><div className={styles.actions}><button type="button" className="button secondary" onClick={close}>닫기</button><button type="button" className="button" onClick={confirm}>답변 삭제하기</button></div></dialog>;
}
