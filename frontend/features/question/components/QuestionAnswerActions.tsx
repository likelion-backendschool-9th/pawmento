"use client";
import Link from "next/link";
import { Icon } from "@/components/Icon";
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
import s from "./QuestionHistory.module.css";

export function QuestionAnswerActions({ pet, answer, actions, disabled, runAnswerAction, onDeleted, onRefresh }: {
  pet: ServerPet; answer: ServerAnswer; actions: ReturnType<typeof questionActions>; disabled: boolean;
  runAnswerAction: (action: () => Promise<void>) => Promise<void>;
  onDeleted: () => void; onRefresh: () => void;
}) {
  const app = useApp(), scope = useDiaryReadScope();
  const reviewChannel = `question-delete-review:${answer.answerId}`;
  const mutation = useQuestionMutation(pet.id, pet.mode);
  const [open, setOpen] = useState(false), [message, setMessage] = useState("");
  useEffect(() => () => scope.cancel(reviewChannel), [scope, reviewChannel]);
  const remove = () => runAnswerAction(async () => {
    setOpen(false);
    await mutation.run(() => app.dependencies.questionWrite.delete(pet.id, answer.answerId, answer.version), onDeleted);
  });
  const review = () => runAnswerAction(async () => {
    setMessage("");
    const ticket = scope.begin(reviewChannel); if (!ticket) return;
    try {
      // 이 화면을 언마운트하지 않고 서버 아이 접근을 다시 확인한다.
      const currentPet = await app.dependencies.accessiblePets.get(pet.id);
      if (!scope.isCurrent(ticket)) return;
      const latest = await app.dependencies.questionRead.answer(pet.id, answer.answerId);
      if (!scope.isCurrent(ticket)) return;
      if (latest.version !== answer.version) { onRefresh(); return; }
      setMessage("현재 답변은 남아 있어요.");
      if (mutation.failure !== "unknown" && questionActions(app.account!.id, currentPet, latest).delete) mutation.clearAfterReview();
    } catch (cause) {
      if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") { scope.reject(ticket, "session-lost"); return; }
      if (cause instanceof ApplicationError && cause.code === "FORBIDDEN") { scope.reject(ticket, "pet-access-lost"); return; }
      if (!scope.reject(ticket, classifyDiaryReadFailure(cause))) return;
      if (questionReadFailure(cause) === "NOT_FOUND") onDeleted();
      else setMessage("삭제 결과를 확인하지 못했어요. 자동으로 다시 요청하지 않아요.");
    }
  });
  return <>
    <QuestionAnswerButtons
      editHref={actions.edit ? `/pets/${pet.id}/questions/answers/${answer.answerId}/edit` : undefined}
      onDelete={actions.delete ? () => setOpen(true) : undefined}
      deleteDisabled={disabled || !!mutation.failure}
      deleteBusy={mutation.busy}
    />
    {open && <QuestionDeleteDialog close={() => setOpen(false)} confirm={() => void remove()} />}
    {mutation.failure && <div className={s.answerFeedback} role="alert"><p>{mutation.failure === "unknown" ? "삭제 결과를 확인하지 못했어요. 자동으로 다시 삭제하지 않고 현재 상태를 확인해 주세요." : writeMessage(mutation.failure)}</p><button type="button" className="button secondary" disabled={disabled} onClick={() => void review()}>삭제 결과 확인</button></div>}
    {message && <p className={s.answerFeedback} role="status">{message}</p>}
  </>;
}

export function QuestionAnswerButtons({ editHref, onDelete, deleteDisabled, deleteBusy }: {
  editHref?: string;
  onDelete?: () => void;
  deleteDisabled?: boolean;
  deleteBusy?: boolean;
}) {
  return (
    <div className={s.answerButtons} role="group" aria-label="답변 관리">
      {editHref && (
        <Link href={editHref} aria-label="답변 수정" title="답변 수정">
          <Icon name="edit" size={16} />
        </Link>
      )}
      {onDelete && (
        <button type="button" aria-label={deleteBusy ? "답변 삭제 중" : "답변 삭제"} title="답변 삭제"
          aria-haspopup="dialog" disabled={deleteDisabled || deleteBusy} onClick={onDelete}>
          <Icon name="trash" size={16} />
        </button>
      )}
    </div>
  );
}

export function QuestionDeleteDialog({ close, confirm }: { close: () => void; confirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { const node = dialog.current, previous = document.activeElement; node?.showModal(); return () => { node?.close(); if (previous instanceof HTMLElement && previous.isConnected) previous.focus(); }; }, []);
  return <dialog ref={dialog} className={styles.confirm} aria-label="답변 삭제 확인" onCancel={event => { event.preventDefault(); close(); }}><h2>이 답변을 지울까요?</h2><p>연결된 사진과 목소리도 이 답변에서 함께 정리돼요.</p><div className={styles.actions}><button type="button" className="button secondary" onClick={close}>닫기</button><button type="button" className="button" onClick={confirm}>답변 삭제하기</button></div></dialog>;
}
