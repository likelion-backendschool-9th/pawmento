"use client";
import Link from "next/link";
import { RecordActionLink } from "@/components/RecordAction";
import { DiarySubmissionNotice } from "./DiarySubmissionNotice";
import { ServerDiaryActions } from "./ServerDiaryActions";
import { useDiarySubmission } from "../hooks/DiarySubmissionContext";
import { useCallback, useEffect } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { CollectionHeading } from "@/components/CollectionHeading";
import { today, formatDate } from "@/lib/date";
import { isCalendarDate, isCalendarMonth } from "../utils/calendarMonth";
import { diaryCard, type diaryReadRoute } from "../utils/diaryReadView";
import type { ServerPet } from "../../pet/types/ServerPet";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { useDiaryQuery } from "../hooks/useDiaryQuery";
import { useDiaryPages } from "../hooks/useDiaryPages";
import { CalendarView } from "./CalendarView";
import { CalendarArchive, CalendarDayList, CalendarRecordList } from "./CalendarArchive";
import calendarStyles from "./Calendar.module.css";
import { PolaroidDiaryCards } from "./PolaroidDiaryList";
import { useDiaryConsent } from "../hooks/DiaryConsentContext";
import { DiaryConsentStatus } from "./PhotoLocationConsent";
import { SavedDiaryLocation } from "./SavedDiaryLocation";
import { ServerDiaryAttachment } from "./ServerDiaryAttachment";
import styles from "../../shell/components/Workspace.module.css";
import mediaStyles from "./ServerDiary.module.css";
import { memoryMapEntryHref } from "@/features/map/utils/memoryMapTabs";
export { DiaryReadBoundary } from "../hooks/DiaryReadContext";

export function ServerDiaryScreen({ pet, route }: { pet: ServerPet; route: NonNullable<ReturnType<typeof diaryReadRoute>> }) {
  if (route.kind === "detail") return <ServerDetail petId={pet.id} diaryId={route.diaryId} mode={pet.mode} />;
  const mapHref = memoryMapEntryHref(pet.id, pet.mode);
  if (route.kind === "calendar") return <>
    <DiarySubmissionNotice petId={pet.id} />
    <CalendarArchive petId={pet.id} mode={pet.mode} mapHref={mapHref}><ServerCalendar petId={pet.id} /></CalendarArchive>
  </>;
  return <>
    <DiarySubmissionNotice petId={pet.id} />
    <CollectionHeading title="다이어리" body="우리의 일상을 기록해요.">
      <RecordActionLink href={`/pets/${pet.id}/diary/new`}>기록 남기기</RecordActionLink>
    </CollectionHeading>
    <ArchiveNavigation petId={pet.id} mode={pet.mode} active="diary" mapHref={mapHref} />
    <ServerDiaryList petId={pet.id} />
  </>;
}
function ServerDiaryList({ petId, date }: { petId: string; date?: string }) {
  const result = useDiaryPages(petId, date);
  const { observe } = useDiarySubmission();
  useEffect(() => { observe(result.items.map(item => item.diaryId)); }, [observe, result.items]);
  const cards = result.items.map(diaryCard);
  const list = <>
    {cards.length > 0 && (date ? <CalendarRecordList cards={cards} /> : <PolaroidDiaryCards cards={cards} />)}
    {result.error && <div className="error" role="alert">일기를 불러오지 못했어요.
      <button className="button secondary" type="button" onClick={result.more}>다시 시도</button>
    </div>}
    {result.loading && !cards.length && <p className={date ? calendarStyles.status : styles.empty} role="status">기억을 펼치는 중…</p>}
    {!result.loading && !result.error && !cards.length && (date
      ? <p className={calendarStyles.status} role="status">이날 남긴 일기가 없어요.</p>
      : <div className={styles.empty} role="status"><h2>아직 남겨진 일기가 없어요</h2><p>함께한 이야기가 이곳에 모일 거예요.</p></div>)}
    {result.hasMore && !result.error && <div className={styles.loadMore}>
      <button className={date ? calendarStyles.writeLink : "button secondary"} type="button" disabled={result.loading} onClick={result.more}>{result.loading ? "불러오는 중…" : "이전 이야기 더 보기"}</button>
    </div>}
  </>;
  return date
    ? <CalendarDayList date={date} busy={result.loading}>{list}</CalendarDayList>
    : <section aria-busy={result.loading}>{list}</section>;
}
function ServerCalendar({ petId }: { petId: string }) {
  const search = useSearchParams();
  const router = useRouter();
  const rawDate = search.get("date"), rawMonth = search.get("month");
  const current = today();
  const latestMonth = current.slice(0, 7);
  const invalid = (rawDate !== null && !isCalendarDate(rawDate, current)) || (rawMonth !== null && !isCalendarMonth(rawMonth, latestMonth));
  const date = invalid ? current : rawDate ?? (rawMonth ? undefined : current);
  const month = date?.slice(0, 7) ?? rawMonth ?? latestMonth;
  const { dependencies } = useApp();
  const load = useCallback(() => dependencies.diaryRead.calendar(petId, month), [dependencies.diaryRead, petId, month]);
  const result = useDiaryQuery("diary-calendar", `${petId}:${month}`, load, true);
  const choose = (date: string) => router.replace(`/pets/${petId}/calendar?date=${date}`, { scroll: false });
  return <>
    {invalid && <p className="error" role="alert">선택할 수 없는 날짜라 오늘을 표시해요. <button type="button" className="text-link" onClick={() => choose(current)}>오늘로 이동</button></p>}
    <section aria-label="월간 달력">
      <CalendarView month={month} selected={date} counts={result.data ? Object.fromEntries(result.data.days.map((day) => [day.date, day.count])) : undefined}
        onMonthChange={(next) => router.replace(`/pets/${petId}/calendar?month=${next}`, { scroll: false })}
        onSelect={choose} onToday={() => choose(current)} />
      {result.error ? <ReadError code={result.error} retry={result.retry} /> : !result.data && <p className={calendarStyles.status} role="status">이달의 기록을 확인하고 있어요…</p>}
    </section>
    {date ? <ServerDiaryList key={`${petId}:${date}`} petId={petId} date={date} /> : <p className={calendarStyles.status} role="status">날짜를 선택해 그날의 이야기를 만나보세요.</p>}
  </>;
}
function ServerDetail({ petId, diaryId, mode }: { petId: string; diaryId: string; mode: ServerPet["mode"] }) {
  const { dependencies } = useApp();
  const selection = useSelectedPetContext();
  const load = useCallback(() => dependencies.diaryRead.get(petId, diaryId), [dependencies.diaryRead, petId, diaryId]);
  const consent = useDiaryConsent();
  const request = consent.request?.petId === petId && consent.request.diaryId === diaryId ? consent.request : null;
  const revision = request?.revision ?? 0;
  const result = useDiaryQuery("diary-detail", `${petId}:${diaryId}:${revision}`, load);
  const record = result.data;
  const acknowledge = consent.acknowledge;
  useEffect(() => {
    if (record) acknowledge(petId, diaryId, revision);
    else if (result.notFound) acknowledge(petId, diaryId, revision, "missing");
  }, [record, result.notFound, petId, diaryId, revision, acknowledge]);
  return <div className={`${styles.detailWrap} ${mediaStyles.readDetail}`}>
    <Link className="text-link" href={`/pets/${petId}/diary`}>← 다이어리</Link>
    <DiaryConsentStatus petId={petId} diaryId={diaryId} refreshFailed={!!result.error} retry={result.retry} />
    {result.error ? (request?.status === "refreshing" ? null : <ReadError code={result.error} retry={result.error === "FORBIDDEN" ? () => void selection.confirm(petId) : result.retry} />) : !record ? <p className={styles.empty} role="status">기억을 펼치는 중…</p> : <>
      <header className={styles.detailHeading}>
        <span className="badge">다이어리</span>
        <h1>{record.title || "제목 없는 일기"}</h1>
        <p>{formatDate(record.recordedDate)} · {record.author.displayName.trim() || "작성자 미상"}</p>
      </header>
      <article className={styles.detail}>
        <div className={styles.detailBody}>
          <p>{record.content}</p>
          <div className={mediaStyles.attachments}>
            {record.attachments.map((file, index) => <ServerDiaryAttachment key={`${record.diaryId}:${file.assetId}`} file={file} index={index} />)}
          </div>
          <SavedDiaryLocation location={record.location} mode={mode} />
          <div className={styles.detailMeta}>
            <span>작성자 {record.author.displayName.trim() || "작성자 미상"}</span>
            <span>기억한 날 {record.recordedDate}</span>
            <span>작성 {new Date(record.createdAt).toLocaleString("ko-KR", { timeZone: "Asia/Seoul" })}</span>
            {record.createdAt !== record.updatedAt && <span>수정 {new Date(record.updatedAt).toLocaleString("ko-KR", { timeZone: "Asia/Seoul" })}</span>}
          </div>
        </div>
      </article>
      <DiarySubmissionNotice petId={petId} record={record} />
      <ServerDiaryActions record={record} latest={result.retry} />
    </>}
  </div>;
}
function ReadError({ code, retry }: { code: string; retry: () => void }) {
  return <div className="error" role="alert">
    {code === "NOT_FOUND" ? "기록을 찾을 수 없어요." : code === "FORBIDDEN" ? "이 기록을 열람할 권한이 없어요." : "기록을 불러오지 못했어요."}
    <button className="button secondary" type="button" onClick={retry}>{code === "FORBIDDEN" ? "접근 다시 확인" : "다시 시도"}</button>
  </div>;
}
