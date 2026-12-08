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
  /** 위치 철회 문의의 처리 기한(보낸 날 + 10일, 한국 시간 `YYYY.MM.DD`). 다른 유형은 null (#956-R6) */
  deadline: string | null;
  /** 기한이 지난 답변 대기 위치 철회 문의 */
  overdue: boolean;
};

export type InquiryRevocationOutcome = "ACCEPTED" | "ON_HOLD" | "MEMBER_NOT_FOUND";

// 위치 철회 처리 결과 (#956-R6). 처리 전이면 eraseStoredLocations 말고는 null이다
export type AdminInquiryRevocationRow = {
  eraseStoredLocations: boolean;
  outcome: InquiryRevocationOutcome | null;
  /** 한국 시간 `YYYY.MM.DD HH:mm` */
  processedAt: string | null;
  processedBy: string | null;
  revocationId: string | null;
  revocationStatus: string | null;
};

export type AdminInquiryDetailRow = AdminInquiryRow & {
  content: string;
  answer: string | null;
  answeredBy: string | null;
  version: number;
  /** 위치 철회 문의만 있다 */
  locationRevocation: AdminInquiryRevocationRow | null;
};

// 철회 처리 뒤의 결과와 문의의 상태·version. 화면은 이 version으로 답변을 저장한다 (#956-R6)
export type AdminInquiryRevocationProcessed = Omit<AdminInquiryRevocationRow, "eraseStoredLocations" | "outcome"> & {
  outcome: InquiryRevocationOutcome;
  status: AdminInquiryRow["status"];
  version: number;
};

/** page는 1부터 센다 */
export type AdminInquiryListResult = { page: number; pageCount: number; items: AdminInquiryRow[] };

// 데모와 실제가 같은 화면을 쓰고 진입점에서 출처만 넘긴다(질문 관리와 같음).
// 실패는 ApplicationError 코드(VALIDATION·NOT_FOUND·CONFLICT·UNAUTHORIZED·FORBIDDEN 등)로 알린다.
// 답변을 막는 409는 INQUIRY_REVOCATION_REQUIRED·INQUIRY_CLOSED다 (#956-R4·R6)
export type AdminInquirySource = {
  list: (status: InquiryStatusFilter, page: number) => Promise<AdminInquiryListResult>;
  get: (id: number) => Promise<AdminInquiryDetailRow>;
  answer: (id: number, version: number, answer: string) => Promise<AdminInquiryDetailRow>;
  /** 위치 철회 처리. 이미 처리했으면 저장된 결과를 돌려준다 (#956-R6) */
  processRevocation: (id: number) => Promise<AdminInquiryRevocationProcessed>;
  /** 데모에서만 둔다. 다른 관리자가 먼저 답변한 상황을 재현한다 */
  simulateOtherAnswer?: (id: number) => Promise<void>;
};
