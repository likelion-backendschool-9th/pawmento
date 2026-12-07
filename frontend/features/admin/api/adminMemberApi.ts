import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { adminMemberStatuses, type AdminMember, type AdminMemberLookup } from "../types/adminMember.ts";

const LONG_MAX = BigInt("9223372036854775807");
const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "회원 정보를 확인하지 못했어요."); };

// 앞자리 0 없는 1 이상 Long 최댓값 이하의 십진 문자열. 큰 수가 반올림되지 않게 숫자로 바꾸지 않고 비교한다 (#665-R1)
export function isMemberIdText(value: unknown): value is string {
  return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= LONG_MAX;
}

// 401은 로그인, 403은 권한, 404는 결과 없음, 400은 입력 오류, 그 밖은 일시 오류다 (#665-R2)
function toLookupError(cause: unknown): unknown {
  if (!(cause instanceof ApiError)) return cause;
  const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN"
    : cause.status === 404 ? "NOT_FOUND" : cause.status === 400 ? "VALIDATION" : "REQUEST_FAILED";
  return new ApplicationError(code, cause.message);
}

// 응답 모양이 다르면(회원 ID가 숫자이거나 모르는 상태 등) 기본값으로 바꾸지 않고 일시 오류로 다룬다 (#665-S5)
function toMember(dto: Partial<Record<keyof AdminMember, unknown>> | null | undefined): AdminMember {
  if (!dto || !isMemberIdText(dto.memberId) || typeof dto.nickname !== "string" || !dto.nickname
    || typeof dto.tag !== "string" || !/^\d{4}$/.test(dto.tag)
    || typeof dto.createdAt !== "string" || Number.isNaN(Date.parse(dto.createdAt))
    || !adminMemberStatuses.includes(dto.status as never)) return invalid();
  return {
    memberId: dto.memberId, nickname: dto.nickname, tag: dto.tag, createdAt: dto.createdAt,
    status: dto.status as AdminMember["status"],
  };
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
  };
}

export type AdminMemberApi = ReturnType<typeof createAdminMemberApi>;
