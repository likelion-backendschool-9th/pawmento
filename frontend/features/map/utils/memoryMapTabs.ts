export type MemoryMapView = "pins" | "walks";
export type MemoryMapTab = { view: MemoryMapView; label: string; href: string };

const DAILY_MEMORY_PINS_LABEL = "기억핀";
const WALK_HISTORY_LABEL = "산책 기록";

export function memoryMapLabels(mode: string) {
  return mode === "GARDEN"
    ? {
        archiveTab: "지도",
        title: "추억 지도",
        eyebrow: "MEMORY MAP",
        intro: "함께 걸은 길과 추억을 남긴 장소를 다시 만나요.",
        pinsPanel: "기억 핀 지도",
        walksPanel: WALK_HISTORY_LABEL,
      }
    : {
        archiveTab: DAILY_MEMORY_PINS_LABEL,
        title: DAILY_MEMORY_PINS_LABEL,
        eyebrow: "MEMORY PINS",
        intro: "추억을 남긴 장소를 지도에서 다시 만나요.",
        pinsPanel: DAILY_MEMORY_PINS_LABEL,
        walksPanel: WALK_HISTORY_LABEL,
      };
}

// 다이어리 탭에서 일반 모드는 기억핀, 기억의 정원은 첫 칸인 산책 기록을 연다 (#1007-S22).
export function memoryMapArchiveLink(petId: string, mode: string) {
  return { label: memoryMapLabels(mode).archiveTab, href: memoryMapTabs(petId, mode)[0].href };
}

export function memoryMapTabs(petId: string, mode: string): MemoryMapTab[] {
  const root = `/pets/${petId}/map`;
  if (mode !== "GARDEN") return [{ view: "pins", label: DAILY_MEMORY_PINS_LABEL, href: root }];
  return [
    { view: "walks", label: WALK_HISTORY_LABEL, href: `${root}/walks` },
    { view: "pins", label: "추억 핀", href: root },
  ];
}
