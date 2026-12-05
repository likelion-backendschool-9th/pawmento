/** 서버가 저장한 위치. null 응답은 위치 없음/NONE으로 추정하지 않는다. */
export type DiaryLocation = {
  mode: "NONE" | "MANUAL" | "AUTO";
  latitude: number | null;
  longitude: number | null;
  placeName: string | null;
  sourceAssetId: string | null;
};
export type DiaryLocationInput = { mode: "NONE" } | { mode: "AUTO" } | {
  mode: "MANUAL"; latitude: number; longitude: number; placeName?: string | null;
};
/** null은 서버가 확인한 후보 없음, undefined는 아직 확인하지 못함이다.
 * placeName은 서버가 보관한 대표 좌표의 주소다. 주소 조회가 꺼져 있거나 찾지 못했으면 null이다(#678-R3) */
export type DiaryLocationCandidate = { sourceAssetId: string; latitude: number; longitude: number; placeName: string | null } | null;
export type DiaryLocationCandidateQuery = {
  petId: string; attachmentIds: string[]; diaryId?: string; version?: number;
};
