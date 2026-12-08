// 관리자 문의 관리 화면이 쓰는 행과 조건 (#956-R3·R4)
export type InquiryStatusFilter = "WAITING" | "ANSWERED" | "CLOSED" | "ALL";

export const inquiryStatusFilters: readonly { value: InquiryStatusFilter; label: string }[] = [
  { value: "WAITING", label: "답변 대기" },
  { value: "ANSWERED", label: "답변 완료" },
  { value: "CLOSED", label: "종료" },
  { value: "ALL", label: "전체" },
];

export type AdminInquiryRow = {
  id: number;
  /** 유형 이름 */
  category: string;
  title: string;
  memberId: string;
  /** `닉네임#태그`, 탈퇴 처리 중이면 `탈퇴한 회원` */
  memberName: string;
  memberWithdrawn: boolean;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  createdAt: string;
  status: Exclude<InquiryStatusFilter, "ALL">;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  answeredAt: string | null;
};

export type AdminInquiryDetailRow = AdminInquiryRow & {
  content: string;
  answer: string | null;
  answeredBy: string | null;
  version: number;
};

/** page는 1부터 센다 */
export type AdminInquiryListResult = { page: number; pageCount: number; items: AdminInquiryRow[] };

// 데모와 실제가 같은 화면을 쓰고 진입점에서 출처만 넘긴다(질문 관리와 같음).
// 실패는 ApplicationError 코드(VALIDATION·NOT_FOUND·CONFLICT·UNAUTHORIZED·FORBIDDEN 등)로 알린다
export type AdminInquirySource = {
  list: (status: InquiryStatusFilter, page: number) => Promise<AdminInquiryListResult>;
  get: (id: number) => Promise<AdminInquiryDetailRow>;
  answer: (id: number, version: number, answer: string) => Promise<AdminInquiryDetailRow>;
  /** 데모에서만 둔다. 다른 관리자가 먼저 답변한 상황을 재현한다 */
  simulateOtherAnswer?: (id: number) => Promise<void>;
};
