import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";

export const REPORT_REASON_LABELS = {
  SPAM: "광고·홍보",
  ABUSE: "욕설·비방",
  HARMFUL: "학대·불쾌한 내용",
  MISINFO: "잘못된 건강·돌봄 정보",
  PRIVACY: "개인정보 노출",
  OTHER: "기타",
};

export type ReportReasonType = keyof typeof REPORT_REASON_LABELS;
export const REPORT_REASON_DETAIL_MAX_LENGTH = 200;

type PostReportInput = {
  reasonType: ReportReasonType;
  reasonDetail?: string;
};

export function createReportApi(http: ApiClient) {
  return {
    async reportPost(postId: string, { reasonType, reasonDetail }: PostReportInput): Promise<void> {
      const targetId = /^[1-9]\d*$/.test(postId) ? Number(postId) : NaN;
      if (!Number.isSafeInteger(targetId)) {
        throw new ApplicationError("VALIDATION", "신고할 글 정보를 확인해 주세요.");
      }

      const detail = reasonDetail?.trim() ?? "";
      const requiresDetail = reasonType === "OTHER";
      if ((requiresDetail && !detail) || detail.length > REPORT_REASON_DETAIL_MAX_LENGTH) {
        const message = requiresDetail
          ? `신고 사유를 1~${REPORT_REASON_DETAIL_MAX_LENGTH}자로 적어 주세요.`
          : `신고 설명은 ${REPORT_REASON_DETAIL_MAX_LENGTH}자까지 입력해 주세요.`;
        throw new ApplicationError("VALIDATION", message);
      }

      const body = { targetType: "POST", targetId, reasonType, ...(detail ? { reasonDetail: detail } : {}) };
      const response = await http.post<unknown>("/reports", body);
      if (
        typeof response !== "object" || response === null || !("reportId" in response) ||
        typeof response.reportId !== "number" || !Number.isInteger(response.reportId) || response.reportId < 1
      ) {
        throw new ApplicationError("INVALID_RESPONSE", "신고 접수 결과를 확인하지 못했어요.");
      }
    },
  };
}

export type ReportApi = ReturnType<typeof createReportApi>;
