/** 서버 조회 모델. 데모 DiaryEntry로 바꾸면서 버전·비공개 위치·첨부 상태를 잃지 않는다. */
export type DiaryReadEntry = {
  diaryId: string;
  petId: string;
  createdBy: string;
  author: { memberId: string; displayName: string };
  title: string | null;
  content: string;
  recordedDate: string;
  createdAt: string;
  updatedAt: string;
  version: number;
  attachments: DiaryReadAttachment[];
  location: null | {
    mode: "NONE" | "MANUAL" | "AUTO";
    latitude: number | null;
    longitude: number | null;
    placeName: string | null;
    sourceAssetId: string | null;
  };
};
export type DiaryReadAttachment = {
  assetId: string;
  type: "IMAGE" | "AUDIO";
  mimeType: string;
  sizeBytes: number;
  durationMs: number | null;
  width: number | null;
  height: number | null;
  contentUrl: string | null;
  thumbnailUrl: string | null;
  available: boolean;
};
export type DiaryReadPage = {
  items: DiaryReadEntry[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};
export type DiaryReadCalendar = {
  petId: string;
  month: string;
  days: { date: string; count: number }[];
};

/** API 경계에서 분류한 화면 요청 실패. 요청 상태는 HTTP 상태/구현을 알지 않는다. */
export type DiaryReadFailure = "session-lost" | "pet-access-lost" | "request-failed";
