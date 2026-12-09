import type { AdminNotice, AdminNoticeApi } from "../../notice/api/adminNoticeApi.ts";
import type { AdminNoticeRow, AdminNoticeSource } from "../types/adminNotice.ts";
import { formatReportTime } from "../utils/reportListState.ts";

export function toNoticeRow(notice: AdminNotice): AdminNoticeRow {
  return {
    id: notice.noticeId,
    title: notice.title,
    body: notice.body,
    createdAt: formatReportTime(notice.createdAt),
    createdBy: notice.createdBy,
    updatedAt: notice.updatedAt === null ? null : formatReportTime(notice.updatedAt),
    updatedBy: notice.updatedBy,
    version: notice.version,
  };
}

// 실제 공지 API를 화면 출처로 바꾼다. 화면의 페이지는 1부터, API는 0부터 센다 (#1065-R3·R6)
export function createHttpNoticeSource(api: AdminNoticeApi): AdminNoticeSource {
  return {
    async list(page) {
      let result = await api.list(page - 1);
      // 요청한 페이지가 범위를 넘어 빈 목록이 오면 마지막 페이지를 다시 읽는다(문의 관리와 같음)
      if (!result.items.length && result.totalPages >= 1 && page > result.totalPages) {
        result = await api.list(result.totalPages - 1);
      }
      return { page: result.page + 1, pageCount: Math.max(1, result.totalPages), items: result.items.map(toNoticeRow) };
    },
    get: async (id) => toNoticeRow(await api.get(id)),
    write: async (draft) => toNoticeRow(await api.write(draft)),
    edit: async (id, version, draft) => toNoticeRow(await api.edit(id, version, draft)),
    remove: (id, version) => api.remove(id, version),
  };
}
