/** 일상 홈의 다이어리 요약(#692-R1). 서버가 계산한 건수·대표 사진이며 위치와 본문은 없다 */
export type DiarySummaryPhoto = { diaryId: string; title: string | null; recordedDate: string; thumbnailUrl: string };
export type DiarySummary = { petId: string; count: number; photos: DiarySummaryPhoto[] };
