import type { ReactNode } from "react";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { RecordActionLink } from "@/components/RecordAction";
import { memoryMapArchiveLink } from "@/features/map/utils/memoryMapTabs";
import { QuestionHeading } from "./QuestionHeading";
import s from "./TodayQuestion.module.css";
import history from "./QuestionHistory.module.css";

export function QuestionHistoryLayout({ pet, showToday = true, children }: {
  pet: { id: string; mode: string };
  showToday?: boolean;
  children: ReactNode;
}) {
  return (
    <div className={`${s.page} ${history.historyPage}`}>
      <QuestionHeading label="QUESTION HISTORY" title="이전 질문">
        {showToday && <RecordActionLink href={`/pets/${pet.id}/questions`}>오늘의 질문</RecordActionLink>}
      </QuestionHeading>
      <ArchiveNavigation petId={pet.id} active="questions" mapLink={memoryMapArchiveLink(pet.id, pet.mode)} variant="underline" />
      {children}
    </div>
  );
}
