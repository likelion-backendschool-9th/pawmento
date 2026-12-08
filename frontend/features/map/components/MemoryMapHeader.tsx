import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { CollectionHeading } from "@/components/CollectionHeading";
import { MEMORY_MAP_TITLE, memoryMapEntryHref, memoryMapIntro, type MemoryMapView } from "../utils/memoryMapTabs";
import { MemoryMapSwitch } from "./MemoryMapSwitch";

// 추억 지도 위쪽(#1007-S23). 산책 기록과 추억 핀이 같은 제목·문구·다이어리 칸·전환을 그대로 써서,
// 칸을 오가도 위쪽이 움직이지 않는다
export function MemoryMapHeader({ pet, view }: { pet: { id: string; mode: string }; view: MemoryMapView }) {
  return <>
    <CollectionHeading title={MEMORY_MAP_TITLE} body={memoryMapIntro(pet.mode)} />
    <ArchiveNavigation petId={pet.id} active="map" mapHref={memoryMapEntryHref(pet.id, pet.mode)} />
    <MemoryMapSwitch petId={pet.id} mode={pet.mode} view={view} />
  </>;
}
