export type ReportStatus = "대기" | "처리 완료" | "기각";
type ReportResolution = Exclude<ReportStatus, "대기">;

export type PreviewReport = {
  id: string;
  title: string;
  reason: string;
  received: string;
  status: ReportStatus;
  memo?: string;
  expired?: boolean;
};

export type PreviewQuestion = {
  id: string;
  text: string;
  mode: "일상" | "정원";
  enabled: boolean;
};

const reports: PreviewReport[] = [
  { id: "보고-001", title: "반복 광고 게시글", reason: "스팸·광고", received: "12.05 14:02", status: "대기" },
  { id: "보고-002", title: "비방성 표현이 포함된 게시글", reason: "욕설·비방", received: "12.05 13:41", status: "대기" },
  { id: "보고-003", title: "부적절한 내용이 포함된 게시글", reason: "부적절한 내용", received: "12.05 12:58", status: "처리 완료", expired: true },
];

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
    ? { ...report, status, memo }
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
