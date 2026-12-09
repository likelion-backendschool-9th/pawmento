import Link from "next/link";
import type { ReactNode } from "react";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { SettingsHeading } from "@/features/mypage/components/SettingsHeading";
import { formatDate } from "@/lib/date";
import type { DiaryCard } from "../types/DiaryCard";
import s from "./Calendar.module.css";

export function CalendarArchive({ petId, mode, mapHref, children }: {
  petId: string;
  mode: string;
  mapHref?: string;
  children: ReactNode;
}) {
  return (
    <div className={s.page}>
      <SettingsHeading label="CALENDAR" title="캘린더" />
      <ArchiveNavigation petId={petId} mode={mode} active="calendar" mapHref={mapHref} />
      <div className={s.archive}>{children}</div>
    </div>
  );
}

export function CalendarDayList({ date, busy, children }: { date: string; busy: boolean; children: ReactNode }) {
  return (
    <section aria-busy={busy} aria-labelledby="calendar-day-heading">
      <h2 className={s.dayHeading} id="calendar-day-heading">
        <time dateTime={date}>{formatDate(date)}</time>
        <Icon name="paw" size={19} />
      </h2>
      {children}
    </section>
  );
}

export function CalendarRecordList({ cards }: { cards: DiaryCard[] }) {
  return (
    <ul className={s.recordList}>
      {cards.map(({ id, petId, title, author, photoUrl, voice }) => (
        <li key={id}>
          <Link className={s.recordLink} href={`/pets/${petId}/diary/${id}`}>
            {photoUrl ? <Photo src={photoUrl} alt="" className={s.recordThumb} /> : (
              <span className={s.recordIcon} aria-hidden="true"><Icon name={voice ? "mic" : "book"} size={20} /></span>
            )}
            <span>
              <span className={s.recordTitle}>{title}</span>
              <span className={s.recordAuthor}>{author}</span>
            </span>
            <Icon name="chevron" size={16} />
          </Link>
        </li>
      ))}
    </ul>
  );
}
