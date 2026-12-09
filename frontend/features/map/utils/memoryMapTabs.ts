export type MemoryMapView = "pins" | "walks";
export type MemoryMapTab = { view: MemoryMapView; label: string; href: string };
export const DAILY_MEMORY_PINS_LABEL = "기억핀";

// 다이어리 → 지도의 칸 구성(#979-R1). 일반 모드는 홈에서 산책과 산책 기록을 쓰므로 기억 핀만 둔다.
// 기억의 정원은 산책 기록을 볼 곳이 여기뿐이라 산책 기록을 왼쪽, 추억 핀을 오른쪽에 둔다(#979-S3)
// 다이어리 → 지도를 눌렀을 때 처음 여는 칸(#1007-S22). 기억의 정원은 산책 기록이 왼쪽 첫 칸이라 산책 기록을 먼저 연다
export function memoryMapEntryHref(petId: string, mode: string): string {
  return memoryMapTabs(petId, mode)[0].href;
}

// 추억 지도 제목 아래 문구(#1007-S24). 두 칸(산책 기록·추억 핀)이 같은 문구를 쓴다.
// 일반 모드의 다이어리 지도에는 기억 핀만 있어(산책 기록은 홈에서 연다) 걸은 길을 말하지 않는다
export const MEMORY_MAP_TITLE = "추억 지도";
export function memoryMapIntro(mode: string): string {
  return mode === "GARDEN" ? "함께 걸은 길과 추억을 남긴 장소를 다시 만나요." : "추억을 남긴 장소를 지도에서 다시 만나요.";
}

export function memoryMapTabs(petId: string, mode: string): MemoryMapTab[] {
  const root = `/pets/${petId}/map`;
  if (mode !== "GARDEN") return [{ view: "pins", label: DAILY_MEMORY_PINS_LABEL, href: root }];
  return [
    { view: "walks", label: "산책 기록", href: `${root}/walks` },
    { view: "pins", label: "추억 핀", href: root },
  ];
}
