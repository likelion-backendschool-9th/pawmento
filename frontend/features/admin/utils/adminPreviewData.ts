import { REPORT_REASON_LABELS, type ReportReasonType } from "../../report/api/reportApi.ts";
import type {
  AdminReportDetailItem, AdminReportDetailSource, AdminReportListQuery, AdminReportListSource, AdminReportPage, AdminReportRow,
  AdminReportSnapshotImage, AdminReportStatus, AdminReportTargetState,
} from "../types/adminReport.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type {
  AdminQuestionRow, AdminQuestionSource, QuestionListFilter, QuestionMode,
} from "../types/adminQuestion.ts";
import type { ActivationDay, AdminOverviewSource } from "../types/adminOverview.ts";
import type {
  AdminMemberListRow, AdminMemberListRowPage, AdminMemberReportItem, AdminMemberReportPage, AdminMemberReportQuery, AdminMemberReportSource, MemberReportRelation,
  AdminMemberSuspension, AdminMemberSuspensionSource,
} from "../types/adminMember.ts";
import { normalizeQuestionInput } from "./questionListState.ts";
import { addDays } from "./overviewState.ts";
export type ReportStatus = "대기" | "처리 완료" | "기각";
export type ReportResolution = Exclude<ReportStatus, "대기">;

export type PreviewReport = {
  id: string;
  /** 같은 글 신고끼리 같은 값이다 (#1088). 없으면 신고마다 다른 글로 본다 */
  targetId?: string;
  title: string;
  reasonType: ReportReasonType;
  reason: string;
  /** UTC ISO-8601. 공용 신고 목록이 한국 시간으로 바꿔 보인다 */
  createdAt: string;
  received: string;
  status: ReportStatus;
  targetStatus: "공개" | "숨김" | "삭제됨";
  snapshot: { title: string; body: string } | null;
  memo?: string;
  /** 상세 API 모양을 위한 예시 값 (#745-R4). 회원 ID는 데모 회원 조회에서 열리는 `예시-101` 표기다 (#745-R5) */
  reporterId: string;
  authorId: string;
  reasonDetail: string | null;
  categoryCode: string;
  snapshotVersion: number;
  targetVersion: number;
  processedAt?: string;
  /** 신고 당시 이미지 (#865-R3). 데모는 정적 예시 이미지를 쓰고 업무 API를 부르지 않는다 */
  snapshotImages?: AdminReportSnapshotImage[];
};

export type { QuestionListFilter, QuestionMode } from "../types/adminQuestion.ts";
export { questionModeFilters, questionStatusFilters } from "../types/adminQuestion.ts";
export { parseQuestionSearch } from "./questionListState.ts";

export type PreviewQuestion = AdminQuestionRow;

// 데모 관리자. 처리자 ID와 내가 한 신고(#1088-R2 mine)에 쓴다
const PREVIEW_ADMIN_ID = "예시-1";

// 예시 신고 ID는 API의 reportId처럼 숫자이고, 커서 이동을 확인하도록 내림차순으로 둔다 (#666 화면과 데이터 흐름)
const reportRows: Omit<PreviewReport, "reason">[] = [
  {
    id: "1004", targetId: "10040", title: "반복 광고 게시글", reasonType: "SPAM", createdAt: "2026-12-05T05:02:00Z", received: "12.05 14:02", status: "대기",
    targetStatus: "공개", reporterId: "예시-101", authorId: "예시-102", reasonDetail: "같은 홍보 글을 하루에 여러 번 올려요",
    // 접수 뒤 버전이 오른 공개 글. 버전 안내를 데모에서 보이게 한다 (#745-R4)
    categoryCode: "LIFE", snapshotVersion: 2, targetVersion: 4,
    snapshot: { title: "반복 광고 게시글", body: "반려동물 용품을 할인 중입니다. 구매 문의는 홍보 계정에 남겨 주세요." },
    // 신고 당시 이미지 두 장 (#865-R3)
    snapshotImages: [
      { assetId: "1", contentUrl: "/images/walk.jpg", thumbnailUrl: "/images/walk.jpg" },
      { assetId: "2", contentUrl: "/images/afternoon.jpg", thumbnailUrl: "/images/afternoon.jpg" },
    ],
  },
  {
    id: "1003", title: "비방성 표현이 포함된 게시글", reasonType: "ABUSE", createdAt: "2026-12-05T04:41:00Z", received: "12.05 13:41", status: "대기",
    targetStatus: "공개", reporterId: "예시-102", authorId: "예시-101", reasonDetail: null,
    categoryCode: "MEMORY", snapshotVersion: 1, targetVersion: 1,
    snapshot: { title: "비방성 표현이 포함된 게시글", body: "이 사진을 올린 보호자는 배려가 없네요. 다음 모임에는 부르지 마세요." },
  },
  {
    id: "1002", title: "보관 기간이 지난 신고", reasonType: "HARMFUL", createdAt: "2026-12-05T03:58:00Z", received: "12.05 12:58", status: "대기",
    targetStatus: "삭제됨", snapshot: null, reporterId: "예시-102", authorId: "예시-103", reasonDetail: null,
    categoryCode: "CARE", snapshotVersion: 1, targetVersion: 2,
  },
  {
    id: "1001", title: "커뮤니티 이용 수칙을 위반한 게시글", reasonType: "SPAM", createdAt: "2026-12-05T02:20:00Z", received: "12.05 11:20", status: "처리 완료",
    targetStatus: "숨김",
    snapshot: { title: "커뮤니티 이용 수칙을 위반한 게시글", body: "동물용품 공동구매 안내를 다시 올립니다." },
    memo: "반복 광고 게시글을 숨김 처리했어요.",
    // 신고 처리용 숨김으로 버전만 오른 글. 숨김 안내를 데모에서 보이게 한다 (#745-R4)
    reporterId: "예시-102", authorId: "예시-101", reasonDetail: "광고예요",
    categoryCode: "LIFE", snapshotVersion: 3, targetVersion: 4, processedAt: "2026-12-05T03:10:00Z",
  },
  // 1004와 같은 글의 대기 신고 (#1088-R4). 1000은 다른 버전을 신고했고, 990은 데모 관리자(예시-1)가 신고해 묶지 않는다
  {
    id: "1000", targetId: "10040", title: "반복 광고 게시글", reasonType: "SPAM", createdAt: "2026-12-05T01:30:00Z", received: "12.05 10:30",
    status: "대기", targetStatus: "공개", reporterId: "예시-103", authorId: "예시-102", reasonDetail: "광고 글이 계속 올라와요",
    categoryCode: "LIFE", snapshotVersion: 1, targetVersion: 4,
    snapshot: { title: "반복 광고 게시글", body: "반려동물 용품을 할인 중입니다." },
  },
  {
    id: "990", targetId: "10040", title: "반복 광고 게시글", reasonType: "SPAM", createdAt: "2026-12-05T00:50:00Z", received: "12.05 09:50",
    status: "대기", targetStatus: "공개", reporterId: PREVIEW_ADMIN_ID, authorId: "예시-102", reasonDetail: null,
    categoryCode: "LIFE", snapshotVersion: 2, targetVersion: 4,
    snapshot: { title: "반복 광고 게시글", body: "반려동물 용품을 할인 중입니다. 구매 문의는 홍보 계정에 남겨 주세요." },
  },
];
// 사유 문구는 사용자 신고 화면의 사유 이름을 그대로 쓴다 (#666-R2)
const reports: PreviewReport[] = reportRows.map((row) => ({ ...row, reason: REPORT_REASON_LABELS[row.reasonType] }));

function getPreviewPage<T>(items: T[], requestedPage: number) {
  const pageSize = 2;
  const pageCount = Math.max(1, Math.ceil(items.length / pageSize));
  const page = Number.isSafeInteger(requestedPage) ? Math.min(Math.max(1, requestedPage), pageCount) : 1;
  const start = (page - 1) * pageSize;

  return { page, pageCount, items: items.slice(start, start + pageSize) };
}

const previewStatus: Record<ReportStatus, AdminReportStatus> = { "대기": "PENDING", "처리 완료": "RESOLVED", "기각": "DISMISSED" };
const previewTargetState: Record<PreviewReport["targetStatus"], AdminReportTargetState> = { "공개": "VISIBLE", "숨김": "HIDDEN", "삭제됨": "DELETED" };

export function toApiReportStatus(status: ReportStatus): AdminReportStatus {
  return previewStatus[status];
}

const previewTargetId = (report: PreviewReport) => report.targetId ?? `${report.id}0`;
const samePendingOf = (reports: PreviewReport[], report: PreviewReport) => reports.filter((other) =>
  other.status === "대기" && previewTargetId(other) === previewTargetId(report));

// reports를 주면 같은 글 대기 수를 싣는다 (#1088-R1)
export function toAdminReportRow(report: PreviewReport, reports?: PreviewReport[]): AdminReportRow {
  return {
    reportId: report.id, status: previewStatus[report.status], reasonType: report.reasonType, createdAt: report.createdAt,
    snapshotTitle: report.snapshot?.title ?? null, snapshotExpired: !report.snapshot, targetState: previewTargetState[report.targetStatus],
    targetPendingCount: reports ? samePendingOf(reports, report).length : null,
  };
}

// 예시 데이터도 실제 API처럼 상태 하나를 신고 ID 내림차순으로, 한 페이지 2건씩 커서로 나눈다 (#666 화면과 데이터 흐름)
export function previewReportPage(reports: PreviewReport[], { status, cursor }: AdminReportListQuery): AdminReportPage {
  const rows = reports.map((report) => toAdminReportRow(report, reports)).filter((row) => row.status === status
    && (cursor === null || BigInt(row.reportId) < BigInt(cursor)))
    .sort((a, b) => (BigInt(b.reportId) > BigInt(a.reportId) ? 1 : -1));
  const items = rows.slice(0, 2);
  return { items, nextCursor: rows.length > 2 ? items[items.length - 1].reportId : null };
}

// onChange는 데모 처리로 바뀐 예시 신고를 받는다. 업무 API는 부르지 않는다 (#746-R4)
export function createPreviewReportSource(
  reports: PreviewReport[], onChange?: (reports: PreviewReport[]) => void,
): AdminReportListSource & AdminReportDetailSource {
  const find = (reportId: string) => {
    const report = reports.find(({ id }) => id === reportId);
    if (!report) throw new ApplicationError("NOT_FOUND", "신고를 찾을 수 없어요.");
    return report;
  };
  return {
    list: async (query) => previewReportPage(reports, query),
    detail: async (reportId) => toPreviewReportDetail(find(reportId), reports),
    async decide(reportId, { resolution, note, alsoDecide = [] }) {
      const report = find(reportId);
      // 실제 API처럼 대기 신고만 처리하고, 이미 처리됐으면 409와 같은 코드다
      if (report.status !== "대기") throw new ApplicationError("CONFLICT", "이미 처리된 신고예요.");
      // 묶은 신고가 같은 글의 대기 신고가 아니면 409, 데모 관리자가 신고한 것이면 403이다 (#1088-R3)
      const also = alsoDecide.map(({ reportId: id, version }) => {
        const other = reports.find((candidate) => candidate.id === String(id));
        if (!other || other.status !== "대기" || version !== 0 || previewTargetId(other) !== previewTargetId(report)) {
          throw new ApplicationError("CONFLICT", "이미 처리된 신고예요.");
        }
        return other;
      });
      if ([report, ...also].some(({ reporterId }) => reporterId === PREVIEW_ADMIN_ID)) {
        throw new ApplicationError("FORBIDDEN", "본인이 신고한 건은 처리할 수 없어요.");
      }
      const next = resolvePreviewReport(reports, reportId, resolution === "DISMISSED" ? "기각" : "처리 완료", note,
        also.map(({ id }) => id));
      onChange?.(next);
      return { ...toPreviewReportDetail(next.find(({ id }) => id === reportId)!, next), alsoDecidedCount: also.length };
    },
  };
}

// 예시 신고를 상세 API 모양으로 바꾼다 (#745-R4). 만료면 스냅샷과 사유 상세가 없다 (#92-R2).
// 같은 글의 다른 대기 신고는 ID 오름차순이고 대기 신고의 버전은 0이다 (#1088-R2)
export function toPreviewReportDetail(report: PreviewReport, reports: PreviewReport[] = [report]): AdminReportDetailItem {
  const processed = report.status !== "대기";
  return {
    reportId: report.id, targetId: `${report.id}0`, reporterId: report.reporterId, authorId: report.authorId,
    status: previewStatus[report.status], reasonType: report.reasonType,
    reasonDetail: report.snapshot ? report.reasonDetail : null, createdAt: report.createdAt, version: processed ? 1 : 0,
    snapshotExpired: !report.snapshot,
    snapshot: report.snapshot && {
      title: report.snapshot.title, body: report.snapshot.body, categoryCode: report.categoryCode, targetVersion: report.snapshotVersion,
      images: report.snapshotImages ?? [],
    },
    targetState: previewTargetState[report.targetStatus], targetVersion: report.targetVersion,
    processedBy: processed ? PREVIEW_ADMIN_ID : null,
    processedAt: processed ? report.processedAt ?? report.createdAt : null,
    resolutionNote: processed ? report.memo ?? "" : null,
    samePending: samePendingOf(reports, report).filter(({ id }) => id !== report.id)
      .sort((a, b) => (BigInt(a.id) > BigInt(b.id) ? 1 : -1))
      .map((other) => ({
        reportId: other.id, version: 0, reasonType: other.reasonType, createdAt: other.createdAt,
        sameVersion: other.snapshotVersion === report.snapshotVersion, mine: other.reporterId === PREVIEW_ADMIN_ID,
      })),
    samePendingMore: false,
    alsoDecidedCount: null,
  };
}

export type MemberStatus = "정상";

export type PreviewMember = {
  id: string;
  nickname: string;
  tag: string;
  joinedAt: string;
  status: MemberStatus;
  petRoles: ("소유" | "가족")[];
  reportRelations: Partial<Record<string, MemberReportRelation>>;
};

const members: PreviewMember[] = [
  {
    id: "예시-101", nickname: "예시회원", tag: "0101",
    joinedAt: "2026.12.01 09:10", status: "정상", petRoles: ["소유", "가족"],
    reportRelations: { "1004": "REPORTER", "1003": "TARGET_AUTHOR", "1001": "TARGET_AUTHOR" },
  },
  {
    id: "예시-102", nickname: "예시회원", tag: "0102",
    joinedAt: "2026.12.02 10:20", status: "정상", petRoles: ["가족"], reportRelations: {},
  },
];

const memberIdPrefix = "예시-";

export function lookupPreviewMember(input: string) {
  const query = input.trim();
  const idMatch = /^(?:예시-)?([1-9][0-9]*)$/.exec(query);
  if (!idMatch && !/^[^#]+#[0-9]{4}$/.test(query)) {
    return { status: "invalid" } as const;
  }
  // 실제 API의 숫자 회원 ID로도 찾도록 `101`과 `예시-101`을 같은 회원으로 본다.
  const member = members.find(({ id, nickname, tag }) => idMatch
    ? id === memberIdPrefix + idMatch[1]
    : query === `${nickname}#${tag}`);
  if (!member) return { status: "missing" } as const;

  const ownedPetCount = member.petRoles.filter((role) => role === "소유").length;
  return { status: "found", member, ownedPetCount } as const;
}

// 예시 회원 목록도 실제 API처럼 최근 가입 순(회원 ID 내림차순)으로, 한 페이지 20명씩 커서로 나눈다 (#748-R5).
// 예시 회원 ID는 `예시-` 뒤 숫자로 비교한다. 시각은 이미 한국 시간 표기다
export function previewMemberListPage(cursor: string | null): AdminMemberListRowPage {
  const number = (id: string) => BigInt(id.slice(memberIdPrefix.length));
  const rows = members
    .filter(({ id }) => cursor === null || number(id) < number(cursor))
    .sort((a, b) => (number(b.id) > number(a.id) ? 1 : -1))
    .map(({ id, nickname, tag, joinedAt }): AdminMemberListRow => ({
      memberId: id, nickname, tag, createdAt: joinedAt, status: "ACTIVE",
    }));
  const items = rows.slice(0, 20);
  return { items, nextCursor: rows.length > 20 ? items[items.length - 1].memberId : null };
}

// 예시 회원의 관련 신고도 실제 API처럼 신고 ID 내림차순으로, 한 페이지 2건씩 커서로 나눈다.
// 처리 메모는 회원 화면에 보이지 않고 처리 시각만 보인다 (#748-R3)
export function previewMemberReportPage(reports: PreviewReport[], { memberId, cursor }: AdminMemberReportQuery): AdminMemberReportPage {
  const member = members.find(({ id }) => id === memberId);
  const rows = reports.flatMap((report): AdminMemberReportItem[] => {
    const relation = member?.reportRelations[report.id];
    if (!relation || (cursor !== null && BigInt(report.id) >= BigInt(cursor))) return [];
    const processed = report.status !== "대기";
    return [{
      reportId: report.id, relation, status: previewStatus[report.status], reasonType: report.reasonType,
      createdAt: report.createdAt, processedAt: processed ? report.processedAt ?? report.createdAt : null,
    }];
  }).sort((a, b) => (BigInt(b.reportId) > BigInt(a.reportId) ? 1 : -1));
  const items = rows.slice(0, 2);
  return { items, nextCursor: rows.length > 2 ? items[items.length - 1].reportId : null };
}

export function createPreviewMemberReportSource(reports: PreviewReport[]): AdminMemberReportSource {
  return { listReports: async (query) => previewMemberReportPage(reports, query) };
}

const questionRows: [number, QuestionMode, boolean, string, string][] = [
  [1, "일상", true, "오늘 함께한 순간 중 무엇을 기억하고 싶나요?", "2026.11.20 09:00"],
  [2, "정원", false, "우리 친구에게 편지를 쓴다면 어떤 말로 시작할까요?", "2026.11.21 09:00"],
  [3, "일상", true, "오늘 산책에서 가장 오래 머문 곳은 어디였나요?", "2026.11.24 09:00"],
  [4, "정원", true, "오늘 다시 떠올리고 싶은 우리 친구의 모습은 무엇인가요?", "2026.11.26 09:00"],
  [5, "일상", false, "오늘 새로 알게 된 습관이 있었나요?", "2026.11.28 09:00"],
  [6, "일상", true, "오늘의 Best 장면을 한 문장으로 남겨 볼까요?", "2026.12.01 09:00"],
  [7, "정원", true, "함께 걷던 길 중 가장 생각나는 곳은 어디인가요?", "2026.12.03 09:00"],
];

const questions: PreviewQuestion[] = questionRows.map(([id, mode, enabled, text, at]) => ({
  id, mode, enabled, text, createdAt: at, updatedAt: at, version: 0,
}));

export function getPreviewQuestionPage(items: PreviewQuestion[], filter: QuestionListFilter, requestedPage: number) {
  const q = filter.q.toLowerCase();
  const filtered = items
    .filter((item) => item.text.toLowerCase().includes(q)
      && (filter.mode === "전체" || item.mode === filter.mode)
      && (filter.status === "전체" || item.enabled === (filter.status === "활성")))
    .sort((a, b) => b.id - a.id);
  return getPreviewPage(filtered, requestedPage);
}

// 예시 시계는 데모 기준 시각 또는 마지막 변경 시각에서 1분씩 흐른다. 시각 문자열은 한국 시간 `YYYY.MM.DD HH:mm`이다.
const previewClockStart = "2026.12.05 15:00";

function nextPreviewTime(items: PreviewQuestion[]) {
  const latest = items.reduce((max, { updatedAt }) => updatedAt > max ? updatedAt : max, previewClockStart);
  const [year, month, day, hour, minute] = latest.split(/[. :]+/).map(Number);
  const next = new Date(Date.UTC(year, month - 1, day, hour, minute + 1));
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${next.getUTCFullYear()}.${pad(next.getUTCMonth() + 1)}.${pad(next.getUTCDate())} ${pad(next.getUTCHours())}:${pad(next.getUTCMinutes())}`;
}

export function createPreviewQuestion(items: PreviewQuestion[], mode: QuestionMode, input: string) {
  const text = normalizeQuestionInput(input);
  if (!text) return { status: "invalid" } as const;
  const at = nextPreviewTime(items);
  const question: PreviewQuestion = {
    id: Math.max(0, ...items.map(({ id }) => id)) + 1, mode, text, enabled: true, createdAt: at, updatedAt: at, version: 0,
  };
  return { status: "saved" as const, question, questions: [...items, question] };
}

export function updatePreviewQuestion(items: PreviewQuestion[], id: number, expectedVersion: number,
  change: { text: string } | { enabled: boolean }) {
  const current = items.find((item) => item.id === id);
  if (!current) return { status: "missing" } as const;
  const text = "text" in change ? normalizeQuestionInput(change.text) : current.text;
  if (!text) return { status: "invalid" } as const;
  if (current.version !== expectedVersion) return { status: "conflict" } as const;
  const question: PreviewQuestion = {
    ...current, text, enabled: "enabled" in change ? change.enabled : current.enabled,
    updatedAt: nextPreviewTime(items), version: current.version + 1,
  };
  return { status: "saved" as const, question, questions: items.map((item) => item.id === id ? question : item) };
}

// 다른 관리자가 같은 질문을 먼저 저장한 상황을 예시로 만든다.
export function applyOtherAdminQuestionEdit(items: PreviewQuestion[], id: number) {
  const current = items.find((item) => item.id === id);
  if (!current) return items;
  const result = updatePreviewQuestion(items, id, current.version, { text: `${current.text} (다른 관리자 수정)` });
  return result.status === "saved" ? result.questions : items;
}

// 예시 질문을 실제 화면과 같은 출처로 감싼다. 변경은 이 출처 안에만 남고 초기화하면 새 출처를 만든다 (#750 화면과 데이터 흐름)
export function createPreviewQuestionSource(initial: PreviewQuestion[] = questions): AdminQuestionSource {
  let items = initial;
  const fail = (code: string, message: string): never => { throw new ApplicationError(code, message); };
  const find = (id: number) => items.find((item) => item.id === id) ?? fail("NOT_FOUND", "해당 질문을 찾을 수 없어요.");
  return {
    list: async (filter, page) => getPreviewQuestionPage(items, filter, page),
    get: async (id) => find(id),
    async create(mode, text) {
      const result = createPreviewQuestion(items, mode, text);
      if (result.status === "invalid") return fail("VALIDATION", "질문 문구를 확인해 주세요.");
      items = result.questions;
      return result.question;
    },
    async update(id, version, change) {
      const result = updatePreviewQuestion(items, id, version, change);
      if (result.status === "missing") return fail("NOT_FOUND", "해당 질문을 찾을 수 없어요.");
      if (result.status === "invalid") return fail("VALIDATION", "질문 문구를 확인해 주세요.");
      if (result.status === "conflict") return fail("CONFLICT", "다른 관리자가 먼저 이 질문을 바꿨어요.");
      items = result.questions;
      return result.question;
    },
    async simulateOtherEdit(id) {
      items = applyOtherAdminQuestionEdit(items, id);
    },
  };
}

export function createAdminPreview(): { reports: PreviewReport[]; questions: PreviewQuestion[] } {
  return { reports, questions };
}

// alsoIds는 같은 결과로 함께 처리할 같은 글 신고다 (#1088-R3). 글 상태는 같은 글 신고 모두에 반영한다
export function resolvePreviewReport(
  reports: PreviewReport[], id: string, status: ReportResolution, memo: string, alsoIds: string[] = [],
) {
  const main = reports.find((report) => report.id === id && report.status === "대기");
  if (!main) return reports;
  const ids = new Set([id, ...alsoIds]);
  const processedAt = new Date().toISOString();
  // 공개 글을 숨기면 실제 숨김처럼 글 버전도 오른다 (#864-R2)
  const hides = status === "처리 완료" && main.targetStatus === "공개";
  return reports.map((report) => {
    const decided = ids.has(report.id) && report.status === "대기" ? { status, memo, processedAt } : {};
    const hidden = hides && previewTargetId(report) === previewTargetId(main)
      ? { targetStatus: "숨김" as const, targetVersion: main.targetVersion + 1 } : {};
    return { ...report, ...decided, ...hidden };
  });
}

export function reportCounts(reports: PreviewReport[]) {
  const counts: Record<ReportStatus, number> = { "대기": 0, "처리 완료": 0, "기각": 0 };
  for (const report of reports) counts[report.status] += 1;
  return counts;
}

const recentDays = [
  [12, 7], [15, 10], [16, 11], [14, 9], [20, 13], [23, 16], [28, 20],
];

export function previewDays(period: 7 | 30) {
  const earlierDays = Array.from({ length: 23 }, (_, index) => [8 + index % 8, 4 + index % 6]);
  return [...earlierDays, ...recentDays].slice(-period).map(([signups, firstRecords], index) => {
    const date = new Date(Date.UTC(2026, 11, 6 - period + index));
    return { label: `${date.getUTCMonth() + 1}/${date.getUTCDate()}`, signups, firstRecords };
  });
}

// 데모의 오늘. 예시 집계는 이 날을 종료일로 둔다 (#752-R3)
export const PREVIEW_TODAY = "2026-12-05";

// 예시 집계를 실제 API처럼 요청한 기간의 날짜마다 돌려준다. 값은 previewDays와 같다
export function previewActivation({ from, to }: { from: string; to: string }): ActivationDay[] {
  const values = [...Array.from({ length: 23 }, (_, index) => [8 + index % 8, 4 + index % 6]), ...recentDays];
  const offset = Math.round((Date.parse(`${PREVIEW_TODAY}T00:00:00Z`) - Date.parse(`${to}T00:00:00Z`)) / 86_400_000);
  const length = Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000) + 1;
  return Array.from({ length }, (_, index) => {
    const [signupCount, firstRecordCount] = values[values.length - offset - length + index] ?? [0, 0];
    return { date: addDays(from, index), signupCount, firstRecordCount };
  });
}

// 데모 운영 현황 출처. 신고 요약·최근 신고는 예시 신고에서, 오류 요약은 고정 표본에서 읽는다 (#752-R3)
export function createPreviewOverviewSource(reports: PreviewReport[]): AdminOverviewSource {
  return {
    today: () => PREVIEW_TODAY,
    activation: async (range) => previewActivation(range),
    summary: async () => {
      const counts = reportCounts(reports);
      return {
        pending: counts["대기"], resolved: counts["처리 완료"], dismissed: counts["기각"], unclassified: 0, total: reports.length,
      };
    },
    recentReports: async () => previewReportPendingRows(reports).slice(0, 3),
    errors: previewErrors,
  };
}

function previewReportPendingRows(reports: PreviewReport[]) {
  return reports.map((report) => toAdminReportRow(report, reports)).filter((row) => row.status === "PENDING")
    .sort((a, b) => (BigInt(b.reportId) > BigInt(a.reportId) ? 1 : -1));
}

const recentErrorRows = [
  { stage: "반려동물 등록", failed: 2, completed: 125, code: "PET_REGISTRATION", trace: "예시-등록-01" },
  { stage: "사진 업로드", failed: 4, completed: 147, code: "UPLOAD_LIMIT", trace: "예시-업로드-01" },
  { stage: "사진 검증", failed: 3, completed: 141, code: "PHOTO_VALIDATION", trace: "예시-검증-01" },
  { stage: "프로필 연결", failed: 1, completed: 138, code: "PHOTO_LINK", trace: "예시-연결-01" },
];

export function previewErrors(period: 7 | 30) {
  if (period === 7) return recentErrorRows;
  const earlierPeriodCounts = [[5, 403], [11, 471], [8, 456], [4, 440]];
  return recentErrorRows.map((row, index) => ({
    ...row,
    failed: row.failed + earlierPeriodCounts[index][0],
    completed: row.completed + earlierPeriodCounts[index][1],
  }));
}

// 데모 이용 정지 출처 (#1017-R5, #1017-S8). 예시 회원의 정지를 이 출처 안에만 두고 업무 API는 부르지 않는다.
// 진입점이 한 번 만들어 들고 있으면 메뉴를 옮겨도 정지 상태가 이어진다. 정지 안내 메일은 늘 보낸 것으로 둔다
export function createPreviewSuspensionSource(now: () => Date = () => new Date()): AdminMemberSuspensionSource {
  // 회원 ID별 정지. 최근 정지가 앞이다
  const store = new Map<string, AdminMemberSuspension[]>([["예시-102", [{
    suspensionId: "1", startsAt: "2026-11-01T05:00:00Z", endsAt: "2026-11-04T05:00:00Z", reason: "광고 글 반복 게시",
    suspendedBy: PREVIEW_ADMIN_ID, liftedAt: "2026-11-02T01:00:00Z", liftedBy: PREVIEW_ADMIN_ID, liftReason: "오신고 확인",
    noticeAttemptedAt: "2026-11-01T05:00:00Z", noticeSentAt: "2026-11-01T05:00:01Z", noticeFailedAt: null,
  }]]]);
  let nextId = 2;
  const find = (memberId: string) => {
    if (!members.some(({ id }) => id === memberId)) throw new ApplicationError("NOT_FOUND", "회원을 찾을 수 없어요.");
    return store.get(memberId) ?? [];
  };
  const activeOf = (items: AdminMemberSuspension[]) =>
    items.find((item) => item.liftedAt === null && Date.parse(item.endsAt) > now().getTime()) ?? null;
  const changed = () => new ApplicationError("CONFLICT", "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.");
  return {
    async history(memberId) {
      const items = find(memberId);
      return { active: activeOf(items), items: [...items] };
    },
    async suspend({ memberId, days, reason }) {
      const items = find(memberId);
      if (activeOf(items)) throw new ApplicationError("CONFLICT", "이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.");
      const start = now();
      const at = start.toISOString();
      const suspension: AdminMemberSuspension = {
        suspensionId: String(nextId++), startsAt: at, endsAt: new Date(start.getTime() + days * 86_400_000).toISOString(),
        reason: reason.trim(), suspendedBy: PREVIEW_ADMIN_ID, liftedAt: null, liftedBy: null, liftReason: null,
        noticeAttemptedAt: at, noticeSentAt: at, noticeFailedAt: null,
      };
      store.set(memberId, [suspension, ...items]);
      return { suspensionId: suspension.suspensionId, mailSent: true };
    },
    async lift({ memberId, suspensionId, reason }) {
      const items = find(memberId);
      const active = activeOf(items);
      if (!active || active.suspensionId !== suspensionId) throw changed();
      const lifted = { ...active, liftedAt: now().toISOString(), liftedBy: PREVIEW_ADMIN_ID, liftReason: reason.trim() };
      store.set(memberId, items.map((item) => item === active ? lifted : item));
    },
    async resendNotice({ memberId, suspensionId }) {
      const active = activeOf(find(memberId));
      if (!active || active.suspensionId !== suspensionId) throw changed();
      throw new ApplicationError("CONFLICT", "이미 안내 메일을 보냈어요.");
    },
  };
}
