import type { AdminNoticeDraft } from "../../notice/api/adminNoticeApi.ts";

export type { AdminNoticeDraft };

// 관리자 공지 관리 화면이 쓰는 행 (#1065-R6)
export type AdminNoticeRow = {
  id: number;
  title: string;
  body: string;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  createdAt: string;
  createdBy: string;
  /** 한국 시간 `YYYY.MM.DD HH:mm`. 고친 적이 없으면 null */
  updatedAt: string | null;
  updatedBy: string | null;
  version: number;
};

/** page는 1부터 센다 */
export type AdminNoticeListResult = { page: number; pageCount: number; items: AdminNoticeRow[] };

// 데모와 실제가 같은 화면을 쓰고 진입점에서 출처만 넘긴다(문의 관리와 같음).
// 실패는 ApplicationError 코드(VALIDATION·NOT_FOUND·CONFLICT·UNAUTHORIZED·FORBIDDEN 등)로 알린다 (#1065-R6)
export type AdminNoticeSource = {
  list: (page: number) => Promise<AdminNoticeListResult>;
  get: (id: number) => Promise<AdminNoticeRow>;
  write: (draft: AdminNoticeDraft) => Promise<AdminNoticeRow>;
  edit: (id: number, version: number, draft: AdminNoticeDraft) => Promise<AdminNoticeRow>;
  remove: (id: number, version: number) => Promise<void>;
  /** 데모에서만 둔다. 다른 관리자가 먼저 고친 상황을 재현한다 */
  simulateOtherEdit?: (id: number) => Promise<void>;
};
