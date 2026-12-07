import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { ActivationDay } from "../types/adminOverview.ts";
import { isActivationDays } from "../utils/overviewState.ts";
import { adminGet } from "./adminApiError.ts";

// 관리자 운영 지표 API (#751). 응답 모양이 다르면 기본값으로 바꾸지 않고 오류로 처리한다 (#752-R1)
export function createAdminMetricsApi(http: ApiClient) {
  return {
    async activation({ from, to }: { from: string; to: string }, signal?: AbortSignal): Promise<ActivationDay[]> {
      const query = new URLSearchParams({ from, to });
      const days = await adminGet<unknown>(http, `/admin/metrics/activation?${query}`, signal);
      if (!isActivationDays(days, { from, to })) {
        throw new ApplicationError("INVALID_RESPONSE", "가입·첫 기록 집계를 확인하지 못했어요.");
      }
      return days.map(({ date, signupCount, firstRecordCount }) => ({ date, signupCount, firstRecordCount }));
    },
  };
}
