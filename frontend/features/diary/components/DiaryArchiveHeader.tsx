import type { ReactNode } from "react";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { RecordActionLink } from "@/components/RecordAction";
import { SettingsHeading } from "@/features/mypage/components/SettingsHeading";
import type { memoryMapArchiveLink } from "@/features/map/utils/memoryMapTabs";
import s from "./DiaryArchiveHeader.module.css";

export function DiaryArchiveHeader({ petId, mapLink, notice }: {
  petId: string;
  mapLink: ReturnType<typeof memoryMapArchiveLink>;
  notice?: ReactNode;
}) {
  return (
    <div className={s.header}>
      <div className={s.titleRow}>
        <SettingsHeading label="DIARY" title="다이어리" />
        <RecordActionLink className={s.action} href={`/pets/${petId}/diary/new`}>기록 남기기</RecordActionLink>
      </div>
      {notice}
      <ArchiveNavigation petId={petId} active="diary" mapLink={mapLink} />
    </div>
  );
}
