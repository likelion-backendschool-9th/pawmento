import s from "./JournalEditor.module.css";

export function DiaryWriteHeading({ editing = false }: { editing?: boolean }) {
  return (
    <header>
      <p className={s.headingLabel} lang="en">DIARY</p>
      <h1 className={s.headingTitle}>{editing ? "다이어리 수정" : "다이어리 쓰기"}</h1>
    </header>
  );
}
