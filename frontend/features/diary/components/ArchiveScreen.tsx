"use client";
import Link from "next/link";
import { RecordActionLink } from "@/components/RecordAction";
import { journalItems } from "@/features/diary/utils/journalItems";
import { PolaroidDiaryList } from "./PolaroidDiaryList";

import { CollectionHeading } from "@/components/CollectionHeading";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { useRouter } from "next/navigation";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { CalendarView } from "./CalendarView";
import { CalendarArchive, CalendarDayList, CalendarRecordList } from "./CalendarArchive";
import calendarStyles from "./Calendar.module.css";
import { demoDiaryCard } from "../utils/diaryReadView";
import { isCalendarDate } from "../utils/calendarMonth";
import { useEffect } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { today } from "@/lib/date";
import { validateDate } from "@/lib/date";
import type { DiaryEntry } from "../types/DiaryEntry";
import type { Pet } from "../../pet/types/Pet";
import styles from "../../shell/components/Workspace.module.css";
import { EmptyState } from "../../shell/components/WorkspaceUi";
import { messageOf } from "../../shell/utils/presentation";
import { memoryMapEntryHref } from "@/features/map/utils/memoryMapTabs";

export function Calendar({ pet, selected, onSelect }: { pet: Pet; selected?: string; onSelect?: (date: string) => void }) {
  const app = useApp();
  const counts: Record<string, number> = {};
  for (const record of journalItems(app.state)) {
    if (record.petId === pet.id && record.kind === "DIARY") counts[record.recordedDate] = (counts[record.recordedDate] ?? 0) + 1;
  }
  return <CalendarView selected={selected} onSelect={onSelect} counts={counts} />;
}

export function ArchiveScreen({
  pet,
  calendar = false,
}: {
  pet: Pet;
  calendar?: boolean;
}) {
  const app = useApp();
  const search = useSearchParams();
  const router = useRouter();
  const current = today();
  const requestedDate = search.get("date") ?? current;
  let date = requestedDate;
  let invalidDate = false;
  try {
    validateDate(date);
    if (!isCalendarDate(date, calendar ? current : undefined)) throw Error("올바른 날짜를 선택해 주세요.");
  } catch {
    date = current;
    invalidDate = true;
  }
  const [limit, setLimit] = useState(9);
  const [result, setResult] = useState<{
    records: DiaryEntry[];
    date?: string;
    total: number;
    hasMore: boolean;
  }>({ records: [], total: 0, hasMore: false });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    let active = true;
    app.dependencies.workspace.diary
      .list(app.account!.id, pet.id, {
        date: calendar ? date : undefined,
        limit,
      })
      .then((value) => {
        if (active) {
          setResult({
            ...value,
            records: value.entries,
            date: calendar ? date : undefined,
          });
          setError("");
        }
      })
      .catch((cause) => {
        if (active) setError(messageOf(cause));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [
    app.dependencies,
    app.account,
    app.state,
    pet.id,
    calendar,
    date,
    limit,
    retry,
  ]);
  const mapHref = memoryMapEntryHref(pet.id, pet.mode);
  const records = !calendar || result.date === date ? result.records : [];
  const invalidDateNotice = invalidDate && (
    <p className="error" role="alert">날짜 주소가 올바르지 않아 오늘의 기록을 보여드려요.</p>
  );
  const list = (
    <>
      {error ? (
        <div className="error" role="alert">
          {error}
          <button
            onClick={() => {
              setLoading(true);
              setRetry((value) => value + 1);
            }}
            className="button secondary"
          >
            다시 시도
          </button>
        </div>
      ) : loading && !records.length ? (
        <p role="status" className={calendar ? calendarStyles.status : styles.empty}>
          기억을 펼치는 중…
        </p>
      ) : records.length ? (
        calendar ? (
          <CalendarRecordList cards={records.map(record => demoDiaryCard(record, app.account ?? undefined))} />
        ) : <PolaroidDiaryList records={records} currentAuthor={app.account ?? undefined} />
      ) : calendar ? (
        <div className={calendarStyles.status}>
          이날 남긴 일기가 없어요.{" "}
          <Link className={calendarStyles.writeLink} href={`/pets/${pet.id}/diary/new?date=${date}`}>이날의 기록 남기기</Link>
        </div>
      ) : (
        <EmptyState
          title="아직 기록이 없는 날이에요"
          body="작은 순간 하나를 남겨볼까요?"
          href={`/pets/${pet.id}/diary/new`}
          action="이날의 기록 남기기"
          actionIcon="edit"
        />
      )}
      {result.hasMore && records.length > 0 && !error && (
        <div className={styles.loadMore}>
          <button
            className={calendar ? calendarStyles.writeLink : "button secondary"}
            disabled={loading}
            onClick={() => {
              setLoading(true);
              setLimit((value) => value + 9);
            }}
          >
            {loading ? "불러오는 중…" : "이전 이야기 더 보기"}
            <Icon name="down" size={16} />
          </button>
        </div>
      )}
    </>
  );
  if (calendar) return (
    <CalendarArchive petId={pet.id} mode={pet.mode} mapHref={mapHref}>
      {invalidDateNotice}
      <Calendar key={date.slice(0, 7)} pet={pet} selected={date} onSelect={(value) => {
        if (value === date && !invalidDate) return;
        if (value !== date) {
          setError("");
          setLoading(true);
          setLimit(9);
        }
        router.replace(`/pets/${pet.id}/calendar?date=${value}`, { scroll: false });
      }} />
      <CalendarDayList date={date} busy={loading}>{list}</CalendarDayList>
    </CalendarArchive>
  );

  return (
    <>
      <CollectionHeading title="다이어리" body="우리의 일상을 기록해요.">
        <RecordActionLink href={`/pets/${pet.id}/diary/new`}>기록 남기기</RecordActionLink>
      </CollectionHeading>
      {invalidDateNotice}
      <ArchiveNavigation petId={pet.id} mode={pet.mode} active="diary" mapHref={mapHref} />
      <section aria-busy={loading}>{list}</section>
    </>
  );
}
