import type { ReactNode } from "react";
import type { DiaryLocation } from "../types/DiaryLocation";
import { SavedDiaryLocation } from "./SavedDiaryLocation";
import editorStyles from "./JournalEditor.module.css";
import styles from "./ServerDiary.module.css";

const writtenDate = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", year: "numeric", month: "long", day: "numeric",
});

export function DiaryDetailHeader({ title, author, createdAt, location, actions }: {
  title: string | null | undefined;
  author: string;
  createdAt: string;
  location?: DiaryLocation | null;
  actions?: ReactNode;
}) {
  const date = new Date(createdAt);
  const showDate = Number.isFinite(date.getTime());
  return (
    <header className={styles.detailHeader}>
      <p className={editorStyles.headingLabel} lang="en">DIARY</p>
      <div className={styles.titleRow}>
        <h1 className={editorStyles.headingTitle}>{title || "제목 없는 일기"}</h1>
        {actions}
      </div>
      <div className={styles.detailInfo}>
        <div className={styles.metadata}>
          <span>작성자 {author}</span>
          {showDate && <span>작성일 <time dateTime={createdAt}>{writtenDate.format(date)}</time></span>}
        </div>
        <SavedDiaryLocation location={location} />
      </div>
    </header>
  );
}
