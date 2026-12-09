import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminNoticeListResult, AdminNoticeRow, AdminNoticeSource } from "../types/adminNotice.ts";
import { checkNoticeDraft } from "./noticeListState.ts";
import { formatReportTime } from "./reportListState.ts";

// 관리자 데모(`/admin-preview?view=notices`)의 예시 공지. 실제 화면과 같은 출처 모양으로 넘긴다 (#1065-R6).
// 시각은 UTC ISO-8601이다
export type PreviewNotice = {
  id: number;
  title: string;
  body: string;
  createdAt: string;
  createdBy: string;
  updatedAt: string | null;
  updatedBy: string | null;
  version: number;
};

const PAGE_SIZE = 20;
const PREVIEW_ADMIN_ID = "1";
const notFound = "이미 지워졌거나 없는 공지예요.";
const conflict = "다른 관리자가 먼저 바꿨어요. 최신 공지를 불러와 주세요.";

export const previewNotices: PreviewNotice[] = [
  { id: 3, title: "12월 정기 점검 안내", body: "12월 15일 새벽 2시부터 4시까지 서비스를 점검해요.\n\n점검 중에는 기록을 저장할 수 없어요.",
    createdAt: "2026-12-05T01:00:00Z", createdBy: PREVIEW_ADMIN_ID, updatedAt: null, updatedBy: null, version: 0 },
  { id: 2, title: "가족 초대 기능이 바뀌었어요", body: "초대 코드로 가족을 더 쉽게 초대할 수 있어요.",
    createdAt: "2026-12-02T03:00:00Z", createdBy: PREVIEW_ADMIN_ID, updatedAt: "2026-12-03T05:30:00Z", updatedBy: "2", version: 1 },
  { id: 1, title: "포멘토를 시작했어요", body: "반려동물과의 하루를 기록해 보세요.",
    createdAt: "2026-11-20T02:00:00Z", createdBy: PREVIEW_ADMIN_ID, updatedAt: null, updatedBy: null, version: 0 },
];

function toRow(notice: PreviewNotice): AdminNoticeRow {
  return {
    ...notice,
    createdAt: formatReportTime(notice.createdAt),
    updatedAt: notice.updatedAt === null ? null : formatReportTime(notice.updatedAt),
  };
}

// 최신 작성순(작성 시각, 같으면 ID 내림차순)이다 (#1065-R3)
export function previewNoticePage(items: PreviewNotice[], requestedPage: number): AdminNoticeListResult {
  const sorted = [...items].sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id);
  const pageCount = Math.max(1, Math.ceil(sorted.length / PAGE_SIZE));
  const page = Math.min(requestedPage, pageCount);
  return { page, pageCount, items: sorted.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE).map(toRow) };
}

export function createPreviewNoticeSource(initial: PreviewNotice[] = previewNotices): AdminNoticeSource {
  let items = initial;
  const fail = (code: string, message: string): never => { throw new ApplicationError(code, message); };
  const find = (id: number) => items.find((item) => item.id === id) ?? fail("NOT_FOUND", notFound);
  const replace = (next: PreviewNotice) => { items = items.map((item) => (item.id === next.id ? next : item)); return next; };
  // 서버와 같은 검사다. 화면이 먼저 막지만 출처도 같은 문구로 거절한다 (#1065-R1)
  const checked = (input: Parameters<AdminNoticeSource["write"]>[0]) => {
    const result = checkNoticeDraft(input);
    return result.ok ? result.draft : fail("VALIDATION", result.title ?? result.body ?? "");
  };
  return {
    list: async (page) => previewNoticePage(items, page),
    get: async (id) => toRow(find(id)),
    async write(input) {
      const draft = checked(input);
      const id = Math.max(0, ...items.map((item) => item.id)) + 1;
      const created: PreviewNotice = { id, ...draft, createdAt: new Date().toISOString(), createdBy: PREVIEW_ADMIN_ID,
        updatedAt: null, updatedBy: null, version: 0 };
      items = [...items, created];
      return toRow(created);
    },
    async edit(id, version, input) {
      const draft = checked(input);
      const current = find(id);
      if (current.version !== version) return fail("CONFLICT", conflict);
      return toRow(replace({ ...current, ...draft, updatedAt: new Date().toISOString(), updatedBy: PREVIEW_ADMIN_ID,
        version: current.version + 1 }));
    },
    async remove(id, version) {
      const current = find(id);
      if (current.version !== version) return fail("CONFLICT", conflict);
      items = items.filter((item) => item.id !== id);
    },
    async simulateOtherEdit(id) {
      const current = find(id);
      replace({ ...current, body: `${current.body}\n\n(다른 관리자가 덧붙인 예시 문장이에요.)`,
        updatedAt: new Date().toISOString(), updatedBy: "2", version: current.version + 1 });
    },
  };
}
