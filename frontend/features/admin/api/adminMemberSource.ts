import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { AdminMember, AdminMemberLookup, AdminMemberRow, AdminMemberSource } from "../types/adminMember.ts";
import { lookupPreviewMember, type PreviewMember } from "../utils/adminPreviewData.ts";
import { parseMemberLookup } from "../utils/memberLookupState.ts";
import { formatReportTime } from "../utils/reportListState.ts";
import type { AdminMemberApi } from "./adminMemberApi.ts";

const toRow = (member: AdminMember): AdminMemberRow => ({ ...member, createdAt: formatReportTime(member.createdAt) });

// 실제 회원 조회 출처 (#665-R2)
export function createHttpMemberSource(api: Pick<AdminMemberApi, "lookup">): AdminMemberSource<AdminMemberLookup> {
  return {
    parse: parseMemberLookup,
    lookup: async (query) => toRow(await api.lookup(query)),
  };
}

export type PreviewMemberRow = AdminMemberRow & { ownedPetCount: number; preview: PreviewMember };

// 데모 출처. 입력 규칙은 기존 데모(#794-S1) 그대로이고, 소유 수와 신고 이력에 쓸 예시 회원을 함께 돌려준다
export function createPreviewMemberSource(): AdminMemberSource<string, PreviewMemberRow> {
  return {
    parse: (input) => lookupPreviewMember(input).status === "invalid" ? null : input.trim(),
    async lookup(query) {
      const result = lookupPreviewMember(query);
      if (result.status !== "found") throw new ApplicationError("NOT_FOUND", "일치하는 회원을 찾을 수 없어요.");
      const { member } = result;
      return {
        memberId: member.id, nickname: member.nickname, tag: member.tag, createdAt: member.joinedAt,
        status: "ACTIVE", ownedPetCount: result.ownedPetCount, preview: member,
      };
    },
  };
}
