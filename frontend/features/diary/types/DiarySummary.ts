/** 일상 홈의 다이어리 요약(#692-R1). 서버가 계산한 건수·대표 사진·지난 오늘이며 위치와 본문은 없다 */
export type DiarySummaryPhoto = { diaryId: string; title: string | null; recordedDate: string; thumbnailUrl: string };
export type DiarySummaryPastDay = { diaryId: string; title: string | null; recordedDate: string; yearsAgo: number; thumbnailUrl: string | null };
export type DiarySummary = { petId: string; today: string; count: number; photos: DiarySummaryPhoto[]; onThisDay: DiarySummaryPastDay[] };
