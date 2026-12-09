import { inquiryStatusFilters, type InquiryRevocationOutcome, type InquiryStatusFilter } from "../types/adminInquiry.ts";
import { LOCATION_WITHDRAWAL_DAYS } from "../../inquiry/utils/inquiryForm.ts";

const ANSWER_MAX = 2000;
// API의 page는 0부터 세고 107374182까지 받는다(오프셋 page × 20이 int에 들어가는 범위, PR #976 리뷰). 화면 쪽은 1부터 센다
const MAX_PAGE = 107_374_183;

// 주소의 조건을 읽는다. status가 없으면 답변 대기, 모르는 값은 전체, 잘못된 page는 1쪽이다 (#956-R3)
export function readInquirySearch(search: URLSearchParams): { status: InquiryStatusFilter; page: number } {
  const raw = search.get("status");
  const status = raw === null ? "WAITING" : inquiryStatusFilters.find(({ value }) => value === raw)?.value ?? "ALL";
  return { status, page: parseInquiryPage(search.get("page")) };
}

export function parseInquiryPage(value: string | null) {
  if (!value || !/^\d{1,9}$/.test(value)) return 1;
  const page = Number(value);
  return page >= 1 && page <= MAX_PAGE ? page : 1;
}

export function parseInquiryId(value: string | null) {
  if (!value || !/^[1-9]\d{0,15}$/.test(value)) return null;
  const id = Number(value);
  return Number.isSafeInteger(id) ? id : null;
}

// 데모(`/admin-preview?view=inquiries&…`)와 실제(`/admin/inquiries?…`)가 같은 주소 형식을 쓴다. 기본값(답변 대기·1쪽)은 뺀다
export function inquirySearch({ status = "WAITING", page = 1, inquiryId }: {
  status?: InquiryStatusFilter;
  page?: number;
  inquiryId?: number;
} = {}) {
  const query = new URLSearchParams();
  if (status !== "WAITING") query.set("status", status);
  if (page > 1) query.set("page", String(page));
  if (inquiryId) query.set("inquiry", String(inquiryId));
  return query;
}

// 서버와 같은 기준이다. 앞뒤 공백을 지우고 코드 포인트로 1~2,000자, 저장할 수 없는 NUL은 거절한다 (#956-R4)
export function normalizeAnswerInput(input: string) {
  const text = input.trim();
  const length = [...text].length;
  return length >= 1 && length <= ANSWER_MAX && !text.includes("\u0000") ? text : null;
}

export function answerLength(input: string) {
  return [...input.trim()].length;
}

// 위치 철회 처리 기한 (#956-R6, 위치정보 이용약관 제8조). 보낸 날(한국 시간 날짜)에 10일을 더한다.
// 한국 시간으로 오늘이 기한 날짜보다 뒤이고 아직 답변 대기면 기한이 지난 것이다
const kstDate = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit" });

export function withdrawalDeadline(createdAt: string, status: string, now: Date = new Date()) {
  const [year, month, day] = kstDate.format(new Date(createdAt)).split("-").map(Number);
  const deadline = new Date(Date.UTC(year, month - 1, day + LOCATION_WITHDRAWAL_DAYS)).toISOString().slice(0, 10);
  const today = kstDate.format(now);
  return { deadline: deadline.replaceAll("-", "."), overdue: status === "WAITING" && today > deadline };
}

export const revocationOutcomeLabels: Record<InquiryRevocationOutcome, string> = {
  ACCEPTED: "철회 처리함",
  ON_HOLD: "처리 보류",
  MEMBER_NOT_FOUND: "회원 탈퇴로 종료",
};

// 전체 철회의 저장 위치 삭제 작업 상태(member의 LocationRevocationStatus). 모르는 값은 그대로 보인다
const revocationStatusLabels: Record<string, string> = { PROCESSING: "지우는 중", COMPLETED: "삭제 완료" };
export function revocationStatusLabel(status: string) {
  return revocationStatusLabels[status] ?? status;
}

// 철회 처리 결과에 맞춰 답변 입력칸에 채워 두는 문구 (#956-R6). 탈퇴로 종료된 문의는 답변하지 않으므로 없다
export function revocationAnswerTemplate(outcome: InquiryRevocationOutcome, eraseStoredLocations: boolean): string | null {
  if (outcome === "ON_HOLD")
    return eraseStoredLocations
      ? "문의를 보내신 뒤 위치 이용에 다시 동의하셔서 철회를 처리하지 않았어요. 지금도 철회를 원하시면 문의하기로 다시 요청해 주세요."
      : "이전 문의는 보류 상태예요. 지금도 철회를 원하시면 문의하기에서 현재 철회 범위를 확인하고 다시 요청해 주세요.";
  if (outcome !== "ACCEPTED") return null;
  return eraseStoredLocations
    ? "요청하신 위치정보 이용 동의 철회를 처리했어요. 이제 산책 기록, 다이어리 위치, 내 위치 같은 위치 기능은 쓸 수 없고, 다이어리와 사진의 위치·장소 이름, 기억핀, 산책 기록을 지우고 있어요. 다이어리 글과 사진은 그대로 남아요."
    : "요청하신 위치정보 이용 동의 철회를 처리했어요. 이제 산책 기록, 다이어리 위치, 내 위치 같은 위치 기능은 쓸 수 없고, 저장된 위치는 그대로 남아 있어요. 다른 기능은 그대로 쓸 수 있어요.";
}
