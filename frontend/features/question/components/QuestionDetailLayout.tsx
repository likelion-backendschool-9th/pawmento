import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import s from "./QuestionHistory.module.css";
import today from "./TodayQuestion.module.css";

export function QuestionDetailLayout({ historyHref, question, children }: {
  historyHref: string;
  question?: { number: number | undefined; status: string; text: string };
  children: ReactNode;
}) {
  return (
    <div className={s.detailPage}>
      <Link className={s.historyBack} href={historyHref}>
        <Icon name="chevron" size={16} /> 이전 질문
      </Link>
      {question && (
        <header className={s.questionHeading}>
          <div className={s.historyMeta}>
            {question.number !== undefined && <span className={today.number}>#{question.number}</span>}
            <span>{question.status}</span>
          </div>
          <h1 className={today.questionTitle}>{question.text}</h1>
        </header>
      )}
      {children}
    </div>
  );
}
