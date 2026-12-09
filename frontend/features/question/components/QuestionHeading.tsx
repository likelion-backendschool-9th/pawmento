import type { ReactNode } from "react";
import s from "./TodayQuestion.module.css";

export function QuestionHeading({ title, label, body, children }: {
  title: string;
  label?: string;
  body?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <header className={label ? s.writerHeading : s.screenHeading}>
      <div className={s.headingRow}>
        {label ? (
          <div>
            <p className={s.headingLabel} lang="en">{label}</p>
            <h1>{title}</h1>
          </div>
        ) : <h1>{title}</h1>}
        {children}
      </div>
      {body && <p>{body}</p>}
    </header>
  );
}
