import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { REPORT_REASON_LABELS, type ReportReasonType } from "../../report/api/reportApi.ts";
import {
  adminMemberStatuses, memberReportRelations, type AdminLiftSuspension, type AdminMember, type AdminMemberListItem,
  type AdminMemberListPage, type AdminMemberLookup, type AdminMemberReportItem, type AdminMemberReportPage,
  type AdminMemberReportQuery, type AdminMemberSuspension, type AdminMemberSuspensionHistory, type AdminNoticeResult,
  type AdminResendNotice, type AdminSuspendMember, type AdminSuspendResult,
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

const invalidSuspension = (): never => { throw new ApplicationError("INVALID_RESPONSE", "이용 정지 정보를 확인하지 못했어요."); };
const isTimeOrNull = (value: unknown): value is string | null => value === null || isTime(value);

type SuspensionDto = Partial<Record<keyof AdminMemberSuspension, unknown>> | null | undefined;

// 정지 한 건 (#1017-R4). 해제 칸 셋은 모두 null이거나 모두 있다. 모양이 다르면 기본값으로 바꾸지 않고 일시 오류로 다룬다
function toSuspension(dto: SuspensionDto): AdminMemberSuspension {
  if (!dto || typeof dto !== "object" || !isMemberIdText(dto.suspensionId) || !isTime(dto.startsAt) || !isTime(dto.endsAt)
    || typeof dto.reason !== "string" || !dto.reason || !isMemberIdText(dto.suspendedBy)
    || !isTimeOrNull(dto.noticeAttemptedAt) || !isTimeOrNull(dto.noticeSentAt) || !isTimeOrNull(dto.noticeFailedAt)) return invalidSuspension();
  const lifted = dto.liftedAt !== null;
  if (lifted ? !isTime(dto.liftedAt) || !isMemberIdText(dto.liftedBy) || typeof dto.liftReason !== "string" || !dto.liftReason
    : dto.liftedBy !== null || dto.liftReason !== null) return invalidSuspension();
  return {
    suspensionId: dto.suspensionId, startsAt: dto.startsAt, endsAt: dto.endsAt, reason: dto.reason, suspendedBy: dto.suspendedBy,
    liftedAt: lifted ? dto.liftedAt as string : null, liftedBy: lifted ? dto.liftedBy as string : null,
    liftReason: lifted ? dto.liftReason as string : null,
    noticeAttemptedAt: dto.noticeAttemptedAt, noticeSentAt: dto.noticeSentAt, noticeFailedAt: dto.noticeFailedAt,
  };
}

// 지금 정지는 해제되지 않았고 이력에 같은 정지가 있어야 한다 (#1017-R4)
function toSuspensionHistory(dto: { active?: unknown; items?: unknown } | null): AdminMemberSuspensionHistory {
  if (!dto || typeof dto !== "object" || !Array.isArray(dto.items) || dto.active === undefined) return invalidSuspension();
  const items = dto.items.map((item) => toSuspension(item as SuspensionDto));
  const active = dto.active === null ? null : toSuspension(dto.active as SuspensionDto);
  if (active && (active.liftedAt !== null || !items.some((item) => item.suspensionId === active.suspensionId))) return invalidSuspension();
  return { active, items };
}

// 정지 요청의 HTTP 상태를 화면이 구분하는 코드로 바꾼다 (#1017-R5). 결과를 모르는 메일은 409 중에서도 따로 구분한다 (#1017-R7)
function toSuspensionError(cause: unknown): unknown {
  if (!(cause instanceof ApiError)) return cause;
  const code = cause.status === 400 ? "VALIDATION" : cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN"
    : cause.status === 404 ? "NOT_FOUND"
    : cause.status === 409 ? (cause.code === "SUSPENSION_NOTICE_IN_DOUBT" ? "SUSPENSION_NOTICE_IN_DOUBT" : "CONFLICT")
    : "REQUEST_FAILED";
  return new ApplicationError(code, cause.message);
}

async function suspensionRequest<T>(send: () => Promise<T>): Promise<T> {
  try {
    return await send();
  } catch (cause) {
    throw toSuspensionError(cause);
  }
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
    // 지금 정지와 이력 (#1017-R4). 회원 ID는 기본 조회처럼 본문으로 보낸다
    async suspensionHistory(memberId: string, signal?: AbortSignal): Promise<AdminMemberSuspensionHistory> {
      return toSuspensionHistory(await suspensionRequest(() =>
        http.post<{ active?: unknown; items?: unknown } | null>(`/admin/members/suspensions/history`, { memberId }, signal)));
    },
    // 기간 정지 (#1017-R1). 사유는 입력한 그대로 보내고 서버가 앞뒤 공백을 지운다
    async suspend({ memberId, days, reason }: AdminSuspendMember): Promise<AdminSuspendResult> {
      const dto = await suspensionRequest(() =>
        http.post<{ suspensionId?: unknown; mailSent?: unknown } | null>(`/admin/members/suspensions`, { memberId, days, reason }));
      if (!dto || !isMemberIdText(dto.suspensionId) || typeof dto.mailSent !== "boolean") return invalidSuspension();
      return { suspensionId: dto.suspensionId, mailSent: dto.mailSent };
    },
    // 정지 해제 (#1017-R2). 화면은 성공하면 이력을 다시 읽으므로 응답 본문은 쓰지 않는다
    async lift({ memberId, suspensionId, reason }: AdminLiftSuspension): Promise<void> {
      await suspensionRequest(() => http.post<unknown>(`/admin/members/suspensions/lift`, { memberId, suspensionId, reason }));
    },
    // 안내 메일 다시 보내기 (#1017-R7). 결과를 모를 때 관리자가 고른 경우에만 resendInDoubt를 싣는다
    async resendNotice({ memberId, suspensionId, resendInDoubt }: AdminResendNotice): Promise<AdminNoticeResult> {
      const dto = await suspensionRequest(() => http.post<{ mailSent?: unknown; noticeSentAt?: unknown } | null>(
        `/admin/members/suspensions/notice`, resendInDoubt ? { memberId, suspensionId, resendInDoubt } : { memberId, suspensionId }));
      if (!dto || typeof dto.mailSent !== "boolean" || !isTimeOrNull(dto.noticeSentAt)
        || dto.mailSent !== (dto.noticeSentAt !== null)) return invalidSuspension();
      return { mailSent: dto.mailSent, noticeSentAt: dto.noticeSentAt };
    },
  };
}

export type AdminMemberApi = ReturnType<typeof createAdminMemberApi>;
