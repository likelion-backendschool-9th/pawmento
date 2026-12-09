import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { memoryMapArchiveLink } from "@/features/map/utils/memoryMapTabs";
import { SettingsHeading } from "@/features/mypage/components/SettingsHeading";
import s from "./JournalEditor.module.css";

export function DiaryWriteHeader({ petId, mode }: { petId: string; mode: string }) {
  return (
    <div className={s.writeHeader}>
      <SettingsHeading label="DIARY" title="다이어리 쓰기" />
      <ArchiveNavigation petId={petId} active="diary" mapLink={memoryMapArchiveLink(petId, mode)} variant="underline" />
    </div>
  );
}
