import Link from "next/link";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import type { DiaryCard } from "../types/DiaryCard";
import type { DiaryEntry } from "../types/DiaryEntry";
import { demoDiaryCard } from "../utils/diaryReadView";
import s from "./PolaroidDiaryList.module.css";

export function PolaroidDiaryList({ records, currentAuthor }: {
  records: DiaryEntry[];
  currentAuthor?: { id: string; nickname: string };
}) {
  return <PolaroidDiaryCards cards={records.map(record => demoDiaryCard(record, currentAuthor))} />;
}

export function PolaroidDiaryCards({ cards }: { cards: DiaryCard[] }) {
  return (
    <ul className={s.gallery} aria-label="일기 사진 모음">
      {cards.map((record, index) => {
        const { title, author } = record;
        const labelId = `polaroid-diary-${record.id}`;
        const photo = record.photoUrl;
        return (
          <li key={record.id} className={s.item}>
            {index % 2 === 0 && <svg className={s.rope} viewBox="0 0 400 48" preserveAspectRatio="none" aria-hidden="true">
              <path d="M0 5 Q200 43 400 5" fill="none" vectorEffect="non-scaling-stroke" />
            </svg>}
            <Link href={`/pets/${record.petId}/diary/${record.id}`} className={s.link}
              aria-labelledby={`${labelId}-title ${labelId}-date ${labelId}-author ${labelId}-action`}>
              <span id={`${labelId}-action`} hidden>일기 열기</span>
              <figure className={s.polaroid}>
                <span className={s.peg} aria-hidden="true" />
                {photo ? <Photo src={photo} alt={`${title} 사진`} className={s.photo} /> : (
                  <span className={s.note} aria-hidden="true"><Icon name={record.voice ? "mic" : "edit"} size={28} /></span>
                )}
                <figcaption className={s.caption}>
                  <h3 id={`${labelId}-title`} title={title}>{title}</h3>
                  <div className={s.meta}>
                    <time id={`${labelId}-date`} dateTime={record.date}>{record.date.replaceAll("-", ".")}</time>
                    <span id={`${labelId}-author`} className={s.author} title={author}>{author}</span>
                  </div>
                </figcaption>
              </figure>
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
