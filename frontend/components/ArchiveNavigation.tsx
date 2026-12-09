import Link from "next/link";
import { Icon } from "./Icon";
import { DAILY_MEMORY_PINS_LABEL } from "@/features/map/utils/memoryMapTabs";
import s from "./ArchiveNavigation.module.css";

export function ArchiveNavigation({
  petId,
  active,
  mode,
  mapHref,
  variant = "boxed",
}: {
  petId: string;
  active: "diary" | "calendar" | "map" | "questions" | "media";
  mode: string;
  // "지도"가 처음 여는 주소. 기억의 정원은 산책 기록을 먼저 연다(#1007-S22, features/map의 memoryMapEntryHref)
  mapHref?: string;
  variant?: "boxed" | "underline";
}) {
  return (
    <nav className={variant === "underline" ? `${s.tabs} ${s.underline}` : s.tabs} aria-label="다이어리 보기 방식">
      {(
        [
          ["diary", "일기", "book"],
          ["questions", "오늘의 질문", "question"],
          ["calendar", "달력", "calendar"],
          ["map", mode === "GARDEN" ? "지도" : DAILY_MEMORY_PINS_LABEL, "pin"],
        ] as const
      ).map(([page, label, icon]) => (
        <Link
          key={page}
          href={page === "map" && mapHref ? mapHref : `/pets/${petId}/${page}`}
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
