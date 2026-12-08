export type MemoryMapView = "pins" | "walks";
export type MemoryMapTab = { view: MemoryMapView; label: string; href: string };

// 다이어리 → 지도의 칸 구성(#979-R1). 일반 모드는 홈에서 산책과 산책 기록을 쓰므로 기억 핀만 둔다.
// 기억의 정원은 산책 기록을 볼 곳이 여기뿐이라 산책 기록을 왼쪽, 추억 핀을 오른쪽에 둔다(#979-S3)
export function memoryMapTabs(petId: string, mode: string): MemoryMapTab[] {
  const root = `/pets/${petId}/map`;
  if (mode !== "GARDEN") return [{ view: "pins", label: "기억 핀", href: root }];
  return [
    { view: "walks", label: "산책 기록", href: `${root}/walks` },
    { view: "pins", label: "추억 핀", href: root },
  ];
}
