import type { ReactNode } from "react";
import { PetManagementBackLink } from "@/features/pet/components/PetManagementBackLink";
import s from "./QuestionHistory.module.css";
import today from "./TodayQuestion.module.css";

export function QuestionDetailLayout({ historyHref, question, children }: {
  historyHref: string;
  question?: { number: number | undefined; status?: string; text: string };
  children: ReactNode;
}) {
  return (
    <div className={s.detailPage}>
      <PetManagementBackLink href={historyHref}>이전 질문</PetManagementBackLink>
      <div className={s.detailContent}>
        {question && (
          <header className={s.questionHeading}>
            <div className={s.historyMeta}>
              {question.number !== undefined && <span className={today.number}>#{question.number}</span>}
              {question.status && <span>{question.status}</span>}
            </div>
            <h1 className={today.questionTitle}>{question.text}</h1>
          </header>
        )}
        {children}
      </div>
    </div>
  );
}
