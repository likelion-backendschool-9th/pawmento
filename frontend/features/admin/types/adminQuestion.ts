// 관리자 질문 관리 화면이 쓰는 질문 행과 조건 (#800 데모, #750 실제 연동)
export type QuestionMode = "일상" | "정원";

export type AdminQuestionRow = {
  id: number;
  text: string;
  mode: QuestionMode;
  enabled: boolean;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  createdAt: string;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  updatedAt: string;
  version: number;
};

export const questionModeFilters = ["전체", "일상", "정원"] as const;
export const questionStatusFilters = ["전체", "활성", "비활성"] as const;
export type QuestionListFilter = {
  q: string;
  mode: typeof questionModeFilters[number];
  status: typeof questionStatusFilters[number];
};

/** page는 1부터 센다. 요청한 쪽이 범위를 넘으면 실제로 보인 쪽을 돌려준다 */
export type AdminQuestionListResult = { page: number; pageCount: number; items: AdminQuestionRow[] };
export type AdminQuestionChange = { text: string } | { enabled: boolean };

// 데모와 실제가 같은 화면을 쓰고 진입점에서 출처만 넘긴다 (#645-R11, #750 화면과 데이터 흐름).
// 실패는 ApplicationError 코드(VALIDATION·NOT_FOUND·CONFLICT·UNAUTHORIZED·FORBIDDEN 등)로 알린다.
export type AdminQuestionSource = {
  list: (filter: QuestionListFilter, page: number) => Promise<AdminQuestionListResult>;
  get: (id: number) => Promise<AdminQuestionRow>;
  create: (mode: QuestionMode, text: string) => Promise<AdminQuestionRow>;
  update: (id: number, version: number, change: AdminQuestionChange) => Promise<AdminQuestionRow>;
  /** 데모에서만 둔다. 다른 관리자가 먼저 저장한 상황을 재현한다 */
  simulateOtherEdit?: (id: number) => Promise<void>;
};
