import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { RecordActionLink } from "@/components/RecordAction";
import styles from "./HomeScreen.module.css";

export function HomeQuestionCard({ petId, href, action, children }: {
  petId: string;
  href: string;
  action: string;
  children: ReactNode;
}) {
  return <section className={styles.question} aria-label="오늘의 질문">
    <h2><span className={styles.questionMark} aria-hidden="true"><Icon name="book" size={17} /></span>오늘의 질문</h2>
    {children}
    <div className={styles.questionActions}>
      <RecordActionLink className={styles.questionAction} href={href}>{action}</RecordActionLink>
      <Link className={styles.questionHistory} href={`/pets/${petId}/questions/history`}>이전 질문 <Icon name="chevron" size={14} /></Link>
    </div>
  </section>;
}

export function HomeQuestionPreview({ question, answer }: { question: string; answer?: string }) {
  return <>
    <p className={styles.questionText}>{question || "이전 기록의 질문 정보가 없어요."}</p>
    {answer && <p className={styles.answerPreview}>{answer}</p>}
  </>;
}
