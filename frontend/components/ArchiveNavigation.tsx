import Link from "next/link";
import { Icon } from "./Icon";
import s from "./ArchiveNavigation.module.css";

export function ArchiveNavigation({
  petId,
  active,
  mapLink,
  variant = "boxed",
}: {
  petId: string;
  active: "diary" | "calendar" | "map" | "questions" | "media";
  mapLink?: { label: string; href: string };
  variant?: "boxed" | "underline";
}) {
  return (
    <nav className={variant === "underline" ? `${s.tabs} ${s.underline}` : s.tabs} aria-label="다이어리 보기 방식">
      {(
        [
          ["diary", "일기", "book"],
          ["questions", "오늘의 질문", "question"],
          ["calendar", "달력", "calendar"],
          ["map", mapLink?.label ?? "지도", "pin"],
        ] as const
      ).map(([page, label, icon]) => (
        <Link
          key={page}
          href={page === "map" && mapLink ? mapLink.href : `/pets/${petId}/${page}`}
          aria-current={
            active === page || (active === "media" && page === "diary")
              ? "page"
              : undefined
          }
        >
          <Icon name={icon} size={16} />
          {label}
        </Link>
      ))}
    </nav>
  );
}
