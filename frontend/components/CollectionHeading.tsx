import type { ReactNode } from "react";
import s from "./CollectionHeading.module.css";

export function CollectionHeading({ title, label, body, children }: {
  title: string;
  label?: string;
  body?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <header className={s.heading}>
      {label && <p className={s.label} lang="en">{label}</p>}
      <div className={s.titleRow}>
        <h1>{title}</h1>
        {children && <div className={s.action}>{children}</div>}
      </div>
      {body != null && <p>{body}</p>}
    </header>
  );
}
