import type { ReportReasonType } from "../api/reportApi.ts";

export function canSubmitPostReport({ reasonType, reasonDetail, submitting }: {
  reasonType: ReportReasonType | null;
  reasonDetail: string;
  submitting: boolean;
}): boolean {
  return !submitting && reasonType !== null && (reasonType !== "OTHER" || reasonDetail.trim().length > 0);
}
