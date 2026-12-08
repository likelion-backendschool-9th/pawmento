"use client";
import { RecordActionLink } from "@/components/RecordAction";
import { journalItems } from "@/features/diary/utils/journalItems";
import { PolaroidDiaryList } from "./PolaroidDiaryList";

import { CollectionHeading } from "@/components/CollectionHeading";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { useRouter } from "next/navigation";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { CalendarView } from "./CalendarView";
import { isCalendarDate } from "../utils/calendarMonth";
import { useEffect } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { today } from "@/lib/date";
import { formatDate } from "@/lib/date";
import { validateDate } from "@/lib/date";
import type { JournalItem } from "../types/JournalItem";
import type { Pet } from "../../pet/types/Pet";
import styles from "../../shell/components/Workspace.module.css";
import { JournalCard, EmptyState } from "../../shell/components/WorkspaceUi";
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
  const requestedDate = search.get("date") || today();
  let date = requestedDate;
  let invalidDate = false;
  try {
    validateDate(date);
    // 달력이 그릴 수 없는 연도(예: 0000년)도 잘못된 날짜와 같이 오늘로 연다
    if (!isCalendarDate(date)) throw Error("올바른 날짜를 선택해 주세요.");
  } catch {
    date = today();
    invalidDate = true;
  }
  const [limit, setLimit] = useState(9);
  const [result, setResult] = useState<{
    records: Extract<JournalItem, { kind: "DIARY" }>[];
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
            records: value.entries.map((d) => ({
              ...d,
              kind: "DIARY" as const,
            })),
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
  return (
    <>
      <CollectionHeading
        title={calendar ? "캘린더" : "다이어리"}
        body={calendar ? "함께한 순간을 날짜마다 간직해요." : "우리의 일상을 기록해요."}
      >
        <RecordActionLink href={`/pets/${pet.id}/diary/new`}>기록 남기기</RecordActionLink>
      </CollectionHeading>
      {invalidDate && (
        <p className="error" role="alert">
          날짜 주소가 올바르지 않아 오늘의 기록을 보여드려요.
        </p>
      )}
      <ArchiveNavigation
        petId={pet.id}
        active={calendar ? "calendar" : "diary"}
        mapHref={memoryMapEntryHref(pet.id, pet.mode)}
      />
      <div className={calendar ? styles.calendarArchive : ""}>
        {calendar && (
          <section className={styles.fullCalendar}>
            <Calendar
              key={date.slice(0, 7)}
              pet={pet}
              selected={date}
              onSelect={(value) => {
                setLoading(true);
                router.replace(`/pets/${pet.id}/calendar?date=${value}`, {
                  scroll: false,
                });
              }}
            />
          </section>
        )}
        <section aria-busy={loading}>
          {calendar && (
            <h2 className={styles.dayHeading}>{formatDate(date)}의 이야기</h2>
          )}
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
          ) : loading && !result.records.length ? (
            <p role="status" className={styles.empty}>
              기억을 펼치는 중…
            </p>
          ) : result.records.length ? (
            calendar ? (
              <div className={`${styles.recordGrid} ${styles.calendarRecords}`}>
                {result.records.map(record => <JournalCard key={record.id} record={record} />)}
              </div>
            ) : <PolaroidDiaryList records={result.records} currentAuthor={app.account ?? undefined} />
          ) : (
            <EmptyState
              title="아직 기록이 없는 날이에요"
              body="작은 순간 하나를 남겨볼까요?"
              href={`/pets/${pet.id}/diary/new${calendar ? `?date=${date}` : ""}`}
              action="이날의 기록 남기기"
              actionIcon="edit"
            />
          )}
          {result.hasMore && !error && (
            <div className={styles.loadMore}>
              <button
                className="button secondary"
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

        </section>
      </div>
    </>
  );
}
