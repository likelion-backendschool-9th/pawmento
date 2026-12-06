// 관리자 질문 원본 API의 질문과 목록 (#31 관리자 API, #750-R1)
export const adminQuestionModes = ["ACTIVE", "GARDEN"] as const;
export type AdminQuestionMode = typeof adminQuestionModes[number];

export type AdminQuestion = {
  questionId: number;
  mode: AdminQuestionMode;
  content: string;
  enabled: boolean;
  /** UTC ISO-8601 */
  createdAt: string;
  /** UTC ISO-8601 */
  updatedAt: string;
  version: number;
};

export type AdminQuestionPage = {
  items: AdminQuestion[];
  /** 0부터 센 쪽 번호 */
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

/** 값이 없는 조건은 보내지 않는다. page는 0부터 센다 */
export type AdminQuestionListQuery = {
  mode?: AdminQuestionMode;
  enabled?: boolean;
  q?: string;
  page: number;
};

export type AdminQuestionChange = { content: string } | { enabled: boolean };
