import type { AdminReportRow } from "./adminReport.ts";

// 가입·첫 기록 일별 집계 한 날짜 (#751). date는 한국 시간 yyyy-MM-dd다
export type ActivationDay = { date: string; signupCount: number; firstRecordCount: number };
export type ActivationPeriod = 7 | 30;
// 기간을 고를 때 정한 시작·종료일. 다시 시도도 이 값을 그대로 쓴다 (#752-R1)
export type ActivationRange = { period: ActivationPeriod; from: string; to: string };

// 신고 상태 집계 (#747). total은 unclassified를 포함한 전체 수다
export type AdminReportSummary = { pending: number; resolved: number; dismissed: number; unclassified: number; total: number };

// 등록·사진 오류 요약. #754 연결 전까지 데모만 넘긴다 (#752-R3)
export type OverviewErrorRow = { stage: string; failed: number; completed: number; code: string; trace: string };

// 데모와 실제가 같은 운영 현황 화면을 쓰고 진입점에서 출처만 넘긴다 (#752-R3, #645-R11)
export type AdminOverviewSource = {
  /** 한국 시간 오늘(yyyy-MM-dd). 데모는 고정 날짜다 */
  today: () => string;
  activation: (range: { from: string; to: string }) => Promise<ActivationDay[]>;
  summary: () => Promise<AdminReportSummary>;
  /** 대기 신고 첫 페이지의 앞 3건 */
  recentReports: () => Promise<AdminReportRow[]>;
  /** 넘기지 않으면 오류 카드·처리할 일 항목·오류 패널을 접는다 */
  errors?: (period: ActivationPeriod) => OverviewErrorRow[];
};

// errors는 운영 현황에서 고른 기간을 상세에 이어 준다. reportDetail은 최근 신고 행의 상세 주소다 (#745-R1)
export type AdminOverviewLinks = {
  reports: string; pendingReports: string; reportDetail: (reportId: string) => string;
  errors?: (period: ActivationPeriod) => string; login?: string;
};
