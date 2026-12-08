import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { REPORT_REASON_LABELS, type ReportReasonType } from "../../report/api/reportApi.ts";
import {
  adminMemberStatuses, memberReportRelations, type AdminMember, type AdminMemberListItem, type AdminMemberListPage,
  type AdminMemberLookup, type AdminMemberReportItem, type AdminMemberReportPage, type AdminMemberReportQuery,
} from "../types/adminMember.ts";
import { adminReportStatuses } from "../types/adminReport.ts";
import { isMemberIdText } from "../utils/memberLookupState.ts";

const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "회원 정보를 확인하지 못했어요."); };
const invalidReports = (): never => { throw new ApplicationError("INVALID_RESPONSE", "관련 신고를 확인하지 못했어요."); };
const invalidList = (): never => { throw new ApplicationError("INVALID_RESPONSE", "회원 목록을 확인하지 못했어요."); };
const isTime = (value: unknown): value is string => typeof value === "string" && !Number.isNaN(Date.parse(value));

// 401은 로그인, 403은 권한, 404는 결과 없음, 400은 입력 오류, 그 밖은 일시 오류다 (#665-R2)
function toLookupError(cause: unknown): unknown {
  if (!(cause instanceof ApiError)) return cause;
  const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN"
    : cause.status === 404 ? "NOT_FOUND" : cause.status === 400 ? "VALIDATION" : "REQUEST_FAILED";
  return new ApplicationError(code, cause.message);
}

// 응답 모양이 다르면(회원 ID가 숫자이거나 모르는 상태, 소유 수가 없는 등) 기본값으로 바꾸지 않고 일시 오류로 다룬다 (#665-S5, #748-R1)
function toMember(dto: Partial<Record<keyof AdminMember, unknown>> | null | undefined): AdminMember {
  if (!dto || !isMemberIdText(dto.memberId) || typeof dto.nickname !== "string" || !dto.nickname
    || typeof dto.tag !== "string" || !/^\d{4}$/.test(dto.tag) || !isTime(dto.createdAt)
    || !adminMemberStatuses.includes(dto.status as never)
    || typeof dto.ownedPetCount !== "number" || !Number.isSafeInteger(dto.ownedPetCount) || dto.ownedPetCount < 0) return invalid();
  return {
    memberId: dto.memberId, nickname: dto.nickname, tag: dto.tag, createdAt: dto.createdAt,
    status: dto.status as AdminMember["status"], ownedPetCount: dto.ownedPetCount,
  };
}

// 목록 항목은 기본 조회 응답에서 소유 수만 뺀 모양이다 (#748-R4)
function toListItem(dto: Partial<Record<keyof AdminMemberListItem, unknown>> | null | undefined): AdminMemberListItem {
  if (!dto || !isMemberIdText(dto.memberId) || typeof dto.nickname !== "string" || !dto.nickname
    || typeof dto.tag !== "string" || !/^\d{4}$/.test(dto.tag) || !isTime(dto.createdAt)
    || !adminMemberStatuses.includes(dto.status as never)) return invalidList();
  return {
    memberId: dto.memberId, nickname: dto.nickname, tag: dto.tag, createdAt: dto.createdAt,
    status: dto.status as AdminMemberListItem["status"],
  };
}

type ReportItemDto = Partial<Record<keyof AdminMemberReportItem | "targetType", unknown>> | null;

// 신고 ID는 십진 문자열이다. 대상은 지금 글(POST)만 있다 (#748-R2)
function toReportItem(dto: ReportItemDto): AdminMemberReportItem {
  if (!dto || !isMemberIdText(dto.reportId) || !memberReportRelations.includes(dto.relation as never)
    || !adminReportStatuses.includes(dto.status as never) || typeof dto.reasonType !== "string"
    || !(dto.reasonType in REPORT_REASON_LABELS) || dto.targetType !== "POST" || !isTime(dto.createdAt)
    || !(dto.processedAt === null || isTime(dto.processedAt))) return invalidReports();
  return {
    reportId: dto.reportId, relation: dto.relation as AdminMemberReportItem["relation"],
    status: dto.status as AdminMemberReportItem["status"], reasonType: dto.reasonType as ReportReasonType,
    createdAt: dto.createdAt, processedAt: dto.processedAt,
  };
}

// 이력 표와 회원 목록은 401·403만 구분하고 그 밖은 일시 오류다 (#748-R3·R5)
function toReportsError(cause: unknown): unknown {
  if (!(cause instanceof ApiError)) return cause;
  const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN" : "REQUEST_FAILED";
  return new ApplicationError(code, cause.message);
}

export function createAdminMemberApi(http: ApiClient) {
  return {
    // 검색 조건은 주소가 아니라 본문으로 보낸다. 브라우저 기록과 접근·오류 로그에 회원 식별 정보가 남지 않게 한다 (#665-R1)
    async lookup(query: AdminMemberLookup, signal?: AbortSignal): Promise<AdminMember> {
      let dto: Parameters<typeof toMember>[0];
      try {
        dto = await http.post(`/admin/members/lookup`, query, signal);
      } catch (cause) {
        throw toLookupError(cause);
      }
      return toMember(dto);
    },
    // 관련 신고 (#748-R2). 회원 ID와 커서도 본문으로 보낸다. 크기는 서버 기본값(20)을 쓴다
    async listReports({ memberId, cursor }: AdminMemberReportQuery, signal?: AbortSignal): Promise<AdminMemberReportPage> {
      let dto: { items?: unknown; nextCursor?: unknown } | null;
      try {
        dto = await http.post(`/admin/members/reports`, cursor === null ? { memberId } : { memberId, cursor }, signal);
      } catch (cause) {
        throw toReportsError(cause);
      }
      if (!dto || !Array.isArray(dto.items)) return invalidReports();
      if (!(dto.nextCursor === null || isMemberIdText(dto.nextCursor))) return invalidReports();
      return { items: dto.items.map((item) => toReportItem(item as ReportItemDto)), nextCursor: dto.nextCursor };
    },
    // 전체 회원 목록 (#748-R4). 커서가 회원 ID라 본문으로 보내고, 첫 페이지는 빈 본문이다. 크기는 서버 기본값(20)을 쓴다
    async listMembers(cursor: string | null, signal?: AbortSignal): Promise<AdminMemberListPage> {
      let dto: { items?: unknown; nextCursor?: unknown } | null;
      try {
        dto = await http.post(`/admin/members/list`, cursor === null ? {} : { cursor }, signal);
      } catch (cause) {
        throw toReportsError(cause);
      }
      if (!dto || !Array.isArray(dto.items)) return invalidList();
      if (!(dto.nextCursor === null || isMemberIdText(dto.nextCursor))) return invalidList();
      return { items: dto.items.map((item) => toListItem(item as Parameters<typeof toListItem>[0])), nextCursor: dto.nextCursor };
    },
  };
}

export type AdminMemberApi = ReturnType<typeof createAdminMemberApi>;
