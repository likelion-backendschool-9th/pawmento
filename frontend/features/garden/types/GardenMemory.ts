/** 정원 나비 무작위 기억 API 응답(#692-R4). 위치는 없다 */
export type GardenMemoryType = "DIARY" | "QUESTION_ANSWER";
export type ServerGardenMemory = {
  type: GardenMemoryType; id: string; mode: "ACTIVE" | "GARDEN" | null; title: string | null; excerpt: string;
  authorName: string; date: string; thumbnailUrl: string | null; hasAudio: boolean;
};
export type GardenMemoryResult = { candidates: number; memory: ServerGardenMemory | null };
export type GardenMemoryExclude = { type: GardenMemoryType; id: string };
