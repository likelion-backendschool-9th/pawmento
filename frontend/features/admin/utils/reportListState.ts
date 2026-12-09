import { isReportCursor } from "../api/adminReportApi.ts";
import {
  adminReportStatuses, type AdminReportListQuery, type AdminReportRow, type AdminReportStatus, type AdminReportTargetState,
} from "../types/adminReport.ts";

export const reportStatusLabels: Record<AdminReportStatus, string> = { PENDING: "대기", RESOLVED: "처리 완료", DISMISSED: "기각" };
export const reportTargetStateLabels: Record<AdminReportTargetState, string> = {
  VISIBLE: "공개", HIDDEN: "숨김", DELETED: "삭제됨", MISSING: "찾을 수 없음",
};

// 주소의 상태·커서를 읽는다. 상태가 없으면 대기다. 형식에 맞지 않으면 null이고 화면이 대기 첫 페이지로 바꾼다 (#666-R1)
export function parseReportListSearch(search: URLSearchParams): AdminReportListQuery | null {
  const status = search.get("status") ?? "PENDING";
  const cursor = search.get("cursor");
  if (!adminReportStatuses.includes(status as AdminReportStatus)) return null;
  if (cursor !== null && !isReportCursor(cursor)) return null;
  return { status: status as AdminReportStatus, cursor };
}

export function reportListSearch({ status, cursor }: AdminReportListQuery) {
  const query = new URLSearchParams({ status });
  if (cursor) query.set("cursor", cursor);
  return query;
}

// 같은 필터에서 방문한 커서를 순서대로 둔다. 첫 페이지는 null이다
export type CursorHistory = (string | null)[];

// 현재 주소의 커서를 기록에서 찾아 바로 앞 커서로 간다. 마지막 항목 기준이 아니라 브라우저 뒤로 가기와 섞어도 맞다.
// 기록에 없으면 undefined이고 화면은 ‘첫 페이지로’를 보인다 (#666-R1, #806 재리뷰)
export function previousCursor(history: CursorHistory, current: string | null): string | null | undefined {
  if (current === null) return undefined;
  const index = history.indexOf(current);
  return index > 0 ? history[index - 1] : undefined;
}

// 다음 페이지로 갈 때 현재 위치 뒤의 기록을 버리고 새 커서를 더한다
export function rememberNext(history: CursorHistory, current: string | null, next: string): CursorHistory {
  const index = history.indexOf(current);
  const base = index >= 0 ? history.slice(0, index + 1) : [current];
  return [...base, next];
}

const kst = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
});

// 접수 시각(UTC)을 한국 시간 `2026.12.05 14:02`로 보인다
export function formatReportTime(iso: string) {
  const parts = Object.fromEntries(kst.formatToParts(new Date(iso)).map(({ type, value }) => [type, value]));
  return `${parts.year}.${parts.month}.${parts.day} ${parts.hour}:${parts.minute}`;
}

// 지금 조회의 결과만 보인다. 조건이 바뀌면 조회마다 번호를 새로 붙이고 이전 결과를 지운다.
// 같은 조건으로 돌아와도 이번 응답이 올 때까지 이전 행과 커서를 보이지 않고, 이전 요청의 늦은 응답은 버린다 (#666-R2, #817 리뷰)
export type ReportListLoad<R> = { key: string; request: number; result?: R };
export type ReportListLoadAction<R> = { type: "start"; key: string } | { type: "settle"; request: number; result: R };

export function reportListLoad<R>(state: ReportListLoad<R>, action: ReportListLoadAction<R>): ReportListLoad<R> {
  if (action.type === "start") return { key: action.key, request: state.request + 1 };
  return action.request === state.request ? { ...state, result: action.result } : state;
}

// 목록 행의 "같은 글 대기 N건" 배지 (#1088-R1). 대기 신고는 자신을 포함한 수라 2건부터, 처리·기각 신고는 1건부터 붙인다
export function samePendingBadge({ status, targetPendingCount }: Pick<AdminReportRow, "status" | "targetPendingCount">) {
  if (targetPendingCount === null || targetPendingCount < (status === "PENDING" ? 2 : 1)) return null;
  return `같은 글 대기 ${targetPendingCount}건`;
}
