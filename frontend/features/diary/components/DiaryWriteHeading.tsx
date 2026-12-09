import s from "./JournalEditor.module.css";

export function DiaryWriteHeading() {
  return (
    <header>
      <p className={s.headingLabel} lang="en">DIARY</p>
      <h1 className={s.headingTitle}>다이어리 쓰기</h1>
    </header>
  );
}
