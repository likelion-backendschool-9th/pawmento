import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { inquiryCategoryLabel } from "../api/adminInquirySource.ts";
import type { AdminInquiryDetailRow, AdminInquiryListResult, AdminInquirySource, InquiryStatusFilter } from "../types/adminInquiry.ts";
import { normalizeAnswerInput } from "./inquiryListState.ts";
import { formatReportTime } from "./reportListState.ts";

// 관리자 데모(`/admin-preview?view=inquiries`)의 예시 문의. 실제 화면과 같은 출처 모양으로 넘긴다 (#956-R3)
export type PreviewInquiry = {
  id: number;
  category: string;
  title: string;
  content: string;
  memberId: string;
  memberName: string | null;
  status: "WAITING" | "ANSWERED" | "CLOSED";
  createdAt: string;
  answer: string | null;
  answeredBy: string | null;
  answeredAt: string | null;
  version: number;
};

const PAGE_SIZE = 20;
const PREVIEW_ADMIN_ID = "1";

export const previewInquiries: PreviewInquiry[] = [
  { id: 4, category: "BUG", title: "산책 기록이 저장되지 않아요", content: "산책을 끝냈는데 기록 목록에 보이지 않아요.\n어제 저녁 산책이에요.",
    memberId: "101", memberName: "예시회원#0001", status: "WAITING", createdAt: "2026-12-04T09:10:00Z",
    answer: null, answeredBy: null, answeredAt: null, version: 0 },
  { id: 5, category: "ACCOUNT", title: "비밀번호를 바꾸고 싶어요", content: "로그인한 상태에서 비밀번호를 바꾸는 곳을 못 찾겠어요.",
    memberId: "102", memberName: "보리보호자#0002", status: "WAITING", createdAt: "2026-12-04T11:30:00Z",
    answer: null, answeredBy: null, answeredAt: null, version: 0 },
  { id: 6, category: "SERVICE", title: "가족 초대는 몇 명까지 되나요?", content: "가족을 몇 명까지 초대할 수 있는지 궁금해요.",
    memberId: "103", memberName: null, status: "WAITING", createdAt: "2026-12-05T01:00:00Z",
    answer: null, answeredBy: null, answeredAt: null, version: 0 },
  { id: 3, category: "SERVICE", title: "엽서는 어디에서 보나요?", content: "만든 엽서를 다시 보고 싶어요.",
    memberId: "101", memberName: "예시회원#0001", status: "ANSWERED", createdAt: "2026-12-03T02:00:00Z",
    answer: "반려동물 홈의 엽서 메뉴에서 만든 엽서를 다시 볼 수 있어요.", answeredBy: PREVIEW_ADMIN_ID,
    answeredAt: "2026-12-03T05:00:00Z", version: 1 },
  { id: 2, category: "LOCATION_WITHDRAWAL", title: "위치정보 동의 철회 요청", content: "",
    memberId: "104", memberName: null, status: "CLOSED", createdAt: "2026-12-02T03:00:00Z",
    answer: null, answeredBy: null, answeredAt: null, version: 1 },
];

function toDetail(item: PreviewInquiry): AdminInquiryDetailRow {
  return {
    id: item.id,
    category: inquiryCategoryLabel(item.category),
    title: item.title,
    memberId: item.memberId,
    memberName: item.memberName ?? "탈퇴한 회원",
    memberWithdrawn: item.memberName === null,
    createdAt: formatReportTime(item.createdAt),
    status: item.status,
    answeredAt: item.answeredAt === null ? null : formatReportTime(item.answeredAt),
    content: item.content,
    answer: item.answer,
    answeredBy: item.answeredBy,
    version: item.version,
  };
}

// 답변 대기는 먼저 온 문의부터, 나머지와 전체는 최신순이다 (#956-R3)
export function previewInquiryPage(items: PreviewInquiry[], status: InquiryStatusFilter, requestedPage: number): AdminInquiryListResult {
  const matched = items.filter((item) => status === "ALL" || item.status === status)
    .sort((a, b) => (status === "WAITING" ? 1 : -1) * (a.createdAt.localeCompare(b.createdAt) || a.id - b.id));
  const pageCount = Math.max(1, Math.ceil(matched.length / PAGE_SIZE));
  const page = Math.min(requestedPage, pageCount);
  return { page, pageCount, items: matched.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE).map(toDetail) };
}

export function createPreviewInquirySource(initial: PreviewInquiry[] = previewInquiries): AdminInquirySource {
  let items = initial;
  const fail = (code: string, message: string): never => { throw new ApplicationError(code, message); };
  const find = (id: number) => items.find((item) => item.id === id) ?? fail("NOT_FOUND", "문의를 찾을 수 없어요.");
  const replace = (next: PreviewInquiry) => { items = items.map((item) => (item.id === next.id ? next : item)); return next; };
  return {
    list: async (status, page) => previewInquiryPage(items, status, page),
    get: async (id) => toDetail(find(id)),
    async answer(id, version, input) {
      const current = find(id);
      const answer = normalizeAnswerInput(input);
      if (answer === null) return fail("VALIDATION", "답변은 1~2,000자로 입력해 주세요.");
      if (current.status === "CLOSED" || current.version !== version)
        return fail("CONFLICT", "다른 관리자가 먼저 바꿨어요. 최신 문의를 불러와 주세요.");
      return toDetail(replace({ ...current, status: "ANSWERED", answer, answeredBy: PREVIEW_ADMIN_ID,
        answeredAt: new Date().toISOString(), version: current.version + 1 }));
    },
    async simulateOtherAnswer(id) {
      const current = find(id);
      replace({ ...current, status: "ANSWERED", answer: "다른 관리자가 먼저 남긴 예시 답변이에요.", answeredBy: "2",
        answeredAt: new Date().toISOString(), version: current.version + 1 });
    },
  };
}
