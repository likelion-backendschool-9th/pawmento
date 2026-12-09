import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./HomeScreen.module.css";

export function HomeQuestionSection({ petId, href, action, children }: {
  petId: string;
  href: string;
  action: string;
  children: ReactNode;
}) {
  return <section className={styles.homeSection} aria-label="오늘의 질문">
    <header className={styles.sectionHeading}>
      <div>
        <span className={styles.sectionEyebrow} lang="en">TODAY’S QUESTION</span>
        <h2>오늘의 질문</h2>
      </div>
      <Link href={`/pets/${petId}/questions/history`}>지난 질문과 답변 <Icon name="chevron" size={14} /></Link>
    </header>
    <div className={styles.questionDetails}>
      {children}
      <div className={styles.homeActions}>
        <Link className={styles.homePrimary} href={href}>{action} <Icon name="arrow" size={15} /></Link>
      </div>
    </div>
  </section>;
}

export function HomeQuestionPreview({ question, answer }: { question: string; answer?: string }) {
  return <div className={styles.questionNote}>
    <span className={styles.quoteMark} aria-hidden="true">“</span>
    <p className={styles.questionText}>{question || "이전 기록의 질문 정보가 없어요."}</p>
    {answer && <p className={styles.answerPreview}>{answer}</p>}
  </div>;
}
