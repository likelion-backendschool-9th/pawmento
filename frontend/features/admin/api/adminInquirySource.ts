import type { AdminInquiryApi, AdminInquiryDetail, AdminInquiryItem } from "../../inquiry/api/adminInquiryApi.ts";
import type { AdminInquiryDetailRow, AdminInquiryRow, AdminInquirySource } from "../types/adminInquiry.ts";
import { formatReportTime } from "../utils/reportListState.ts";

// 문의 유형 이름. 회원 화면(#981)과 같은 이름이다
const categoryLabels: Record<string, string> = {
  SERVICE: "서비스 이용", BUG: "오류 제보", ACCOUNT: "계정·로그인", LOCATION_WITHDRAWAL: "위치정보 동의 철회", ETC: "기타",
};

export function inquiryCategoryLabel(category: string) {
  return categoryLabels[category] ?? "기타";
}

function toRow(item: AdminInquiryItem): AdminInquiryRow {
  const { member } = item;
  return {
    id: item.inquiryId,
    category: inquiryCategoryLabel(item.category),
    title: item.title,
    memberId: member.memberId,
    memberName: member.withdrawn ? "탈퇴한 회원" : `${member.nickname}#${member.tag}`,
    memberWithdrawn: member.withdrawn,
    createdAt: formatReportTime(item.createdAt),
    status: item.status,
    answeredAt: item.answeredAt === null ? null : formatReportTime(item.answeredAt),
  };
}

function toDetailRow(detail: AdminInquiryDetail): AdminInquiryDetailRow {
  return { ...toRow(detail), content: detail.content, answer: detail.answer, answeredBy: detail.answeredBy, version: detail.version };
}

// 실제 문의 API를 화면 출처로 바꾼다. 화면의 쪽은 1부터, API는 0부터 센다 (#956-R3·R4)
export function createHttpInquirySource(api: AdminInquiryApi): AdminInquirySource {
  return {
    async list(status, page) {
      const query = status === "ALL" ? {} : { status };
      let result = await api.list({ ...query, page: page - 1 });
      // 요청한 쪽이 범위를 넘어 빈 목록이 오면 마지막 쪽을 다시 읽는다(질문 관리와 같음)
      if (!result.items.length && result.totalPages >= 1 && page > result.totalPages) {
        result = await api.list({ ...query, page: result.totalPages - 1 });
      }
      return { page: result.page + 1, pageCount: Math.max(1, result.totalPages), items: result.items.map(toRow) };
    },
    get: async (id) => toDetailRow(await api.get(id)),
    answer: async (id, version, answer) => toDetailRow(await api.answer(id, version, answer)),
  };
}
