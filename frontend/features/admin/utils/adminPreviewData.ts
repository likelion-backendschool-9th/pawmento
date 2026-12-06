export type ReportStatus = "대기" | "처리 완료" | "기각";
export type ReportResolution = Exclude<ReportStatus, "대기">;

export type PreviewReport = {
  id: string;
  title: string;
  reason: string;
  received: string;
  status: ReportStatus;
  targetStatus: "공개" | "숨김" | "삭제됨";
  snapshot: { title: string; body: string } | null;
  memo?: string;
};

export type PreviewQuestion = {
  id: string;
  text: string;
  mode: "일상" | "정원";
  enabled: boolean;
};

const reports: PreviewReport[] = [
  {
    id: "보고-001", title: "반복 광고 게시글", reason: "스팸·광고", received: "12.05 14:02", status: "대기",
    targetStatus: "공개",
    snapshot: { title: "반복 광고 게시글", body: "반려동물 용품을 할인 중입니다. 구매 문의는 홍보 계정에 남겨 주세요." },
  },
  {
    id: "보고-002", title: "비방성 표현이 포함된 게시글", reason: "욕설·비방", received: "12.05 13:41", status: "대기",
    targetStatus: "공개",
    snapshot: { title: "비방성 표현이 포함된 게시글", body: "이 사진을 올린 보호자는 배려가 없네요. 다음 모임에는 부르지 마세요." },
  },
  {
    id: "보고-003", title: "보관 기간이 지난 신고", reason: "부적절한 내용", received: "12.05 12:58", status: "대기",
    targetStatus: "삭제됨", snapshot: null,
  },
  {
    id: "보고-004", title: "커뮤니티 이용 수칙을 위반한 게시글", reason: "스팸·광고", received: "12.05 11:20", status: "처리 완료",
    targetStatus: "숨김",
    snapshot: { title: "커뮤니티 이용 수칙을 위반한 게시글", body: "동물용품 공동구매 안내를 다시 올립니다." },
    memo: "반복 광고 게시글을 숨김 처리했어요.",
  },
];

export const reportFilters = ["전체", "대기", "처리 완료", "기각"] as const;
export type ReportFilter = typeof reportFilters[number];

function getPreviewPage<T>(items: T[], requestedPage: number) {
  const pageSize = 2;
  const pageCount = Math.max(1, Math.ceil(items.length / pageSize));
  const page = Number.isSafeInteger(requestedPage) ? Math.min(Math.max(1, requestedPage), pageCount) : 1;
  const start = (page - 1) * pageSize;

  return { page, pageCount, items: items.slice(start, start + pageSize) };
}

export function getPreviewReportPage(reports: PreviewReport[], filter: ReportFilter, requestedPage: number) {
  const filtered = filter === "전체" ? reports : reports.filter((report) => report.status === filter);
  return getPreviewPage(filtered, requestedPage);
}

export type MemberStatus = "정상";
export type MemberReportRole = "신고자" | "신고 대상 작성자";

export type PreviewMember = {
  id: string;
  nickname: string;
  tag: string;
  joinedAt: string;
  status: MemberStatus;
  petRoles: ("소유" | "가족")[];
  reportRelations: Partial<Record<string, { role: MemberReportRole; showMemo: boolean }>>;
};

export type PreviewMemberHistoryItem = {
  id: string;
  role: MemberReportRole;
  status: ReportStatus;
  received: string;
  memo?: string;
};

const members: PreviewMember[] = [
  {
    id: "예시-101", nickname: "예시회원", tag: "0101",
    joinedAt: "2026.12.01 09:10", status: "정상", petRoles: ["소유", "가족"],
    reportRelations: {
      "보고-001": { role: "신고자", showMemo: true },
      "보고-002": { role: "신고 대상 작성자", showMemo: false },
      "보고-004": { role: "신고 대상 작성자", showMemo: true },
    },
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

export function getPreviewMemberHistoryPage(member: PreviewMember, reports: PreviewReport[], requestedPage: number) {
  const history = reports.flatMap((report): PreviewMemberHistoryItem[] => {
    const relation = member.reportRelations[report.id];
    if (!relation) return [];
    return [{
      id: report.id,
      role: relation.role,
      status: report.status,
      received: report.received,
      memo: relation.showMemo ? report.memo : undefined,
    }];
  }).sort((a, b) => b.received.localeCompare(a.received));

  return getPreviewPage(history, requestedPage);
}

export function createAdminPreview(): { reports: PreviewReport[]; questions: PreviewQuestion[] } {
  return {
    reports,
    questions: [
      { id: "질문-001", text: "오늘 함께한 순간 중 무엇을 기억하고 싶나요?", mode: "일상", enabled: true },
      { id: "질문-002", text: "우리 친구에게 편지를 쓴다면 어떤 말로 시작할까요?", mode: "정원", enabled: false },
    ],
  };
}

export function resolvePreviewReport(reports: PreviewReport[], id: string, status: ReportResolution, memo: string) {
  return reports.map((report) => report.id === id && report.status === "대기"
    ? {
      ...report,
      status,
      memo,
      targetStatus: status === "처리 완료" && report.targetStatus === "공개" ? "숨김" : report.targetStatus,
    }
    : report);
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
