import s from "./SettingsPages.module.css";

export function SettingsHeading({ label, title }: { label: string; title: string }) {
  return (
    <header>
      <p className={s.headingLabel} lang="en">{label}</p>
      <h1 className={s.headingTitle}>{title}</h1>
    </header>
  );
}
