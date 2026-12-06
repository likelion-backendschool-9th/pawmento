import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { REPORT_REASON_LABELS, type ReportReasonType } from "../../report/api/reportApi.ts";
import {
  adminReportStatuses, type AdminReportListQuery, type AdminReportPage, type AdminReportRow, type AdminReportTargetState,
} from "../types/adminReport.ts";

type ItemDto = {
  reportId: number; targetType: string; targetId: number; status: string; reasonType: string;
  createdAt: string; snapshotTitle: string | null; snapshotExpired: boolean; targetState: string;
};
type PageDto = { items: ItemDto[]; nextCursor: string | number | null };

const targetStates: AdminReportTargetState[] = ["VISIBLE", "HIDDEN", "DELETED", "MISSING"];
const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "신고 목록을 확인하지 못했어요."); };
const positiveId = (value: unknown) => typeof value === "number" && Number.isSafeInteger(value) && value > 0;

// 알 수 없는 상태 값은 기본값으로 바꾸지 않고 오류로 처리한다 (#666 화면과 데이터 흐름)
function toRow(dto: ItemDto): AdminReportRow {
  if (!dto || !positiveId(dto.reportId) || dto.targetType !== "POST" || !positiveId(dto.targetId)
    || !adminReportStatuses.includes(dto.status as never) || !(dto.reasonType in REPORT_REASON_LABELS)
    || typeof dto.createdAt !== "string" || Number.isNaN(Date.parse(dto.createdAt))
    || typeof dto.snapshotExpired !== "boolean" || !targetStates.includes(dto.targetState as never)
    || (dto.snapshotExpired ? dto.snapshotTitle !== null : typeof dto.snapshotTitle !== "string")) return invalid();
  return {
    reportId: String(dto.reportId),
    status: dto.status as AdminReportRow["status"],
    reasonType: dto.reasonType as ReportReasonType,
    createdAt: dto.createdAt,
    snapshotTitle: dto.snapshotTitle,
    snapshotExpired: dto.snapshotExpired,
    targetState: dto.targetState as AdminReportTargetState,
  };
}

export function createAdminReportApi(http: ApiClient) {
  return {
    async list({ status, cursor }: AdminReportListQuery, signal?: AbortSignal): Promise<AdminReportPage> {
      const query = new URLSearchParams({ status });
      if (cursor) query.set("cursor", cursor);
      let dto: PageDto;
      try {
        dto = await http.get<PageDto>(`/admin/reports?${query}`, signal);
      } catch (cause) {
        if (cause instanceof ApiError) {
          const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN" : "REQUEST_FAILED";
          throw new ApplicationError(code, cause.message);
        }
        throw cause;
      }
      if (!dto || !Array.isArray(dto.items)) return invalid();
      const next = dto.nextCursor === null ? null : String(dto.nextCursor);
      if (next !== null && !isReportCursor(next)) return invalid();
      return { items: dto.items.map(toRow), nextCursor: next };
    },
  };
}

const LONG_MAX = BigInt("9223372036854775807");
// 커서는 양의 10진수 Long 문자열이다 (#92-R1)
export function isReportCursor(value: string) {
  return /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= LONG_MAX;
}
