import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { REPORT_REASON_LABELS, type ReportReasonType } from "../../report/api/reportApi.ts";
import type { AdminReportSummary } from "../types/adminOverview.ts";
import { isCount } from "../utils/overviewState.ts";
import { adminGet } from "./adminApiError.ts";
import {
  adminReportStatuses, type AdminReportDecision, type AdminReportDetailItem, type AdminReportListQuery, type AdminReportPage, type AdminReportRow,
  type AdminReportSamePending, type AdminReportSnapshotImage, type AdminReportStatus, type AdminReportTargetState,
} from "../types/adminReport.ts";

type ItemDto = {
  reportId: number; targetType: string; targetId: number; status: string; reasonType: string;
  createdAt: string; snapshotTitle: string | null; snapshotExpired: boolean; targetState: string;
  targetPendingCount?: unknown;
};
type PageDto = { items: ItemDto[]; nextCursor: string | number | null };

const targetStates: AdminReportTargetState[] = ["VISIBLE", "HIDDEN", "DELETED", "MISSING"];
const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "신고 목록을 확인하지 못했어요."); };
const invalidSummary = (): never => { throw new ApplicationError("INVALID_RESPONSE", "신고 현황을 확인하지 못했어요."); };
const positiveId = (value: unknown) => typeof value === "number" && Number.isSafeInteger(value) && value > 0;

// 알 수 없는 상태 값은 기본값으로 바꾸지 않고 오류로 처리한다 (#666 화면과 데이터 흐름)
function toRow(dto: ItemDto): AdminReportRow {
  if (!dto || !positiveId(dto.reportId) || dto.targetType !== "POST" || !positiveId(dto.targetId)
    || !adminReportStatuses.includes(dto.status as never) || !(dto.reasonType in REPORT_REASON_LABELS)
    || typeof dto.createdAt !== "string" || Number.isNaN(Date.parse(dto.createdAt))
    || typeof dto.snapshotExpired !== "boolean" || !targetStates.includes(dto.targetState as never)
    || (dto.snapshotExpired ? dto.snapshotTitle !== null : typeof dto.snapshotTitle !== "string")
    // 같은 글 대기 수는 없으면 배지를 두지 않고, 있으면 0 이상의 정수다 (#1088-R1)
    || (dto.targetPendingCount !== undefined && !isCount(dto.targetPendingCount))) return invalid();
  return {
    reportId: String(dto.reportId),
    status: dto.status as AdminReportRow["status"],
    reasonType: dto.reasonType as ReportReasonType,
    createdAt: dto.createdAt,
    snapshotTitle: dto.snapshotTitle,
    snapshotExpired: dto.snapshotExpired,
    targetState: dto.targetState as AdminReportTargetState,
    targetPendingCount: dto.targetPendingCount === undefined ? null : dto.targetPendingCount as number,
  };
}

type DetailDto = {
  reportId: unknown; targetType: unknown; targetId: unknown; reporterId: unknown; authorId: unknown; status: unknown;
  reasonType: unknown; reasonDetail: unknown; createdAt: unknown; version: unknown; snapshotExpired: unknown;
  snapshot: { title: unknown; body: unknown; categoryCode: unknown; targetVersion: unknown; images: unknown } | null;
  targetState: unknown; targetVersion: unknown; processedBy: unknown; processedAt: unknown; resolutionNote: unknown;
  samePending?: unknown; samePendingMore?: unknown; alsoDecidedCount?: unknown;
};

const invalidDetail = (): never => { throw new ApplicationError("INVALID_RESPONSE", "신고 상세를 확인하지 못했어요."); };
const isVersion = (value: unknown): value is number => typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
const isTime = (value: unknown): value is string => typeof value === "string" && !Number.isNaN(Date.parse(value));
const isTextOrNull = (value: unknown): value is string | null => value === null || typeof value === "string";

// 화면은 서버가 준 주소만 쓰고, 그 주소가 이 신고·자산의 관리자 이미지 경로일 때만 받는다 (#865-R3)
function toSnapshotImages(images: unknown, reportId: number): AdminReportSnapshotImage[] {
  if (!Array.isArray(images)) return invalidDetail();
  return images.map((image: { assetId?: unknown; contentUrl?: unknown; thumbnailUrl?: unknown } | null) => {
    if (!image || typeof image !== "object" || !positiveId(image.assetId)) return invalidDetail();
    const path = `/api/v1/admin/reports/${reportId}/images/${image.assetId}`;
    if (image.contentUrl !== `${path}/content` || image.thumbnailUrl !== `${path}/thumbnail`) return invalidDetail();
    return { assetId: String(image.assetId), contentUrl: image.contentUrl, thumbnailUrl: image.thumbnailUrl };
  });
}

function toSnapshot(dto: DetailDto): AdminReportDetailItem["snapshot"] {
  // 만료면 스냅샷이 없어야 하고, 만료가 아니면 있어야 한다 (#92-R2)
  if (dto.snapshotExpired) return dto.snapshot === null ? null : invalidDetail();
  const snapshot = dto.snapshot;
  if (!snapshot || typeof snapshot !== "object" || !isTextOrNull(snapshot.title) || !isTextOrNull(snapshot.body)
    || !isTextOrNull(snapshot.categoryCode) || !isVersion(snapshot.targetVersion)) return invalidDetail();
  return {
    title: snapshot.title, body: snapshot.body, categoryCode: snapshot.categoryCode, targetVersion: snapshot.targetVersion,
    images: toSnapshotImages(snapshot.images, dto.reportId as number),
  };
}

// 같은 글의 다른 대기 신고 (#1088-R2). 필드가 없으면 null로 두고 화면은 표·체크박스를 두지 않는다
function toSamePending(dto: DetailDto): Pick<AdminReportDetailItem, "samePending" | "samePendingMore"> {
  if (dto.samePending === undefined) return { samePending: null, samePendingMore: false };
  if (!Array.isArray(dto.samePending) || typeof dto.samePendingMore !== "boolean") return invalidDetail();
  const items = dto.samePending.map((item: Partial<Record<keyof AdminReportSamePending, unknown>> | null): AdminReportSamePending => {
    if (!item || typeof item !== "object" || !positiveId(item.reportId) || item.reportId === dto.reportId
      || !isVersion(item.version) || typeof item.reasonType !== "string" || !(item.reasonType in REPORT_REASON_LABELS)
      || !isTime(item.createdAt) || typeof item.sameVersion !== "boolean" || typeof item.mine !== "boolean") return invalidDetail();
    return {
      reportId: String(item.reportId), version: item.version, reasonType: item.reasonType as ReportReasonType,
      createdAt: item.createdAt, sameVersion: item.sameVersion, mine: item.mine,
    };
  });
  return { samePending: items, samePendingMore: dto.samePendingMore };
}

function toDetail(dto: DetailDto | null): AdminReportDetailItem {
  if (!dto || typeof dto !== "object" || !positiveId(dto.reportId) || dto.targetType !== "POST" || !positiveId(dto.targetId)
    || !positiveId(dto.reporterId) || !positiveId(dto.authorId) || !adminReportStatuses.includes(dto.status as never)
    || typeof dto.reasonType !== "string" || !(dto.reasonType in REPORT_REASON_LABELS) || !isTextOrNull(dto.reasonDetail)
    || !isTime(dto.createdAt) || !isVersion(dto.version) || typeof dto.snapshotExpired !== "boolean"
    || !targetStates.includes(dto.targetState as never)
    // 대상이 없을 때만 현재 버전이 없다
    || (dto.targetState === "MISSING" ? dto.targetVersion !== null : !isVersion(dto.targetVersion))) return invalidDetail();
  // 처리 필드 셋은 모두 null이거나 모두 있다
  const processed = dto.processedAt !== null;
  if (processed ? !positiveId(dto.processedBy) || !isTime(dto.processedAt) || typeof dto.resolutionNote !== "string"
    : dto.processedBy !== null || dto.resolutionNote !== null) return invalidDetail();
  return {
    reportId: String(dto.reportId),
    targetId: String(dto.targetId),
    reporterId: String(dto.reporterId),
    authorId: String(dto.authorId),
    status: dto.status as AdminReportStatus,
    reasonType: dto.reasonType as ReportReasonType,
    reasonDetail: dto.reasonDetail,
    createdAt: dto.createdAt,
    version: dto.version,
    snapshotExpired: dto.snapshotExpired,
    snapshot: toSnapshot(dto),
    targetState: dto.targetState as AdminReportTargetState,
    targetVersion: dto.targetVersion as number | null,
    processedBy: processed ? String(dto.processedBy) : null,
    processedAt: processed ? dto.processedAt as string : null,
    resolutionNote: processed ? dto.resolutionNote as string : null,
    ...toSamePending(dto),
    alsoDecidedCount: dto.alsoDecidedCount === undefined || dto.alsoDecidedCount === null ? null
      : isCount(dto.alsoDecidedCount) ? dto.alsoDecidedCount : invalidDetail(),
  };
}

// 처리 요청의 HTTP 상태를 화면이 구분하는 코드로 바꾼다 (#746-R3). 400·403은 서버 문구를 그대로 넘긴다
function toDecideError(cause: unknown): unknown {
  if (!(cause instanceof ApiError)) return cause;
  const code = cause.status === 400 ? "VALIDATION" : cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN"
    : cause.status === 404 ? "NOT_FOUND" : cause.status === 409 ? "CONFLICT" : "REQUEST_FAILED";
  return new ApplicationError(code, cause.message);
}

export function createAdminReportApi(http: ApiClient) {
  return {
    async list({ status, cursor }: AdminReportListQuery, signal?: AbortSignal): Promise<AdminReportPage> {
      const query = new URLSearchParams({ status });
      if (cursor) query.set("cursor", cursor);
      const dto = await adminGet<PageDto>(http, `/admin/reports?${query}`, signal);
      if (!dto || !Array.isArray(dto.items)) return invalid();
      const next = dto.nextCursor === null ? null : String(dto.nextCursor);
      if (next !== null && !isReportCursor(next)) return invalid();
      return { items: dto.items.map(toRow), nextCursor: next };
    },
    // 신고 상세 (#92-R2, #745-R2). 모양이 계약과 다르면 일시 오류로 안내하도록 INVALID_RESPONSE로 던진다 (#745-R3)
    async detail(reportId: string, signal?: AbortSignal): Promise<AdminReportDetailItem> {
      const dto = await adminGet<DetailDto | null>(http, `/admin/reports/${reportId}`, signal, { notFound: true });
      const detail = toDetail(dto);
      // 형식이 맞아도 요청한 신고가 아니면 다른 신고의 원문·회원을 보이지 않도록 쓰지 않는다 (#745-S3, PR #955 리뷰)
      return detail.reportId === reportId ? detail : invalidDetail();
    },
    // 처리·기각 (#92-R3, #746-R1). 응답은 처리한 뒤의 상세라 상세 조회와 같은 검사를 거친다 (#746-R2)
    async decide(reportId: string, decision: AdminReportDecision): Promise<AdminReportDetailItem> {
      let dto: DetailDto | null;
      try {
        dto = await http.patch<DetailDto | null>(`/admin/reports/${reportId}`, decision);
      } catch (cause) {
        // 2xx인데 본문 JSON이 깨졌으면 서버는 이미 처리했을 수 있다. 일반 저장 실패가 아니라 결과를 확인하지 못한 것으로
        // 보고 상세를 다시 읽게 한다 (#746-R2, PR #1012 리뷰)
        if (cause instanceof SyntaxError) invalidDetail();
        throw toDecideError(cause);
      }
      const detail = toDetail(dto);
      return detail.reportId === reportId ? detail : invalidDetail();
    },
    // 상태별 신고 수 (#747). 다섯 값이 0 이상의 정수이고 total이 네 값의 합일 때만 쓴다 (#752-R2)
    async summary(signal?: AbortSignal): Promise<AdminReportSummary> {
      const dto = await adminGet<Partial<AdminReportSummary> | null>(http, "/admin/reports/summary", signal);
      if (!dto) return invalidSummary();
      const { pending, resolved, dismissed, unclassified, total } = dto;
      if (!isCount(pending) || !isCount(resolved) || !isCount(dismissed) || !isCount(unclassified) || !isCount(total)
        || total !== pending + resolved + dismissed + unclassified) return invalidSummary();
      return { pending, resolved, dismissed, unclassified, total };
    },
  };
}

const LONG_MAX = BigInt("9223372036854775807");
// 커서는 양의 10진수 Long 문자열이다 (#92-R1)
export function isReportCursor(value: string) {
  return /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= LONG_MAX;
}
