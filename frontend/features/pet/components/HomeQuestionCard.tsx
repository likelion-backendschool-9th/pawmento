import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./HomeScreen.module.css";

export function HomeQuestionCard({ petId, href, action, children }: {
  petId: string;
  href: string;
  action: string;
  children: ReactNode;
}) {
  return <section className={styles.question} aria-label="오늘의 질문">
    <h2>오늘의 질문</h2>
    {children}
    <div className={styles.questionActions}>
      <Link className={styles.questionAction} href={href}>{action} <Icon name="arrow" size={15} /></Link>
      <Link className={styles.questionHistory} href={`/pets/${petId}/questions/history`}>이전 질문 <Icon name="chevron" size={14} /></Link>
    </div>
  </section>;
}

export function HomeQuestionPreview({ question, answer }: { question: string; answer?: string }) {
  return <>
    <p className={styles.questionText}>
      <span aria-hidden="true">“</span>
      {question || "이전 기록의 질문 정보가 없어요."}
    </p>
    {answer && <p className={styles.answerPreview}>{answer}</p>}
  </>;
}
