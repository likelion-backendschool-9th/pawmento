import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { WalkStatus } from "../types/Walk.ts";
import type { WalkDayList, WalkDays } from "../types/WalkRecord.ts";
import { isValidDate } from "../utils/walkRecord.ts";
import { loadShareMap } from "./walkShareMapApi.ts";

type WalksDto = {
  walks: {
    walkId: number | string;
    startedAt: string;
    activeSeconds?: number | null;
    endedAt: string | null;
    status: WalkStatus;
    points: { latitude: number; longitude: number; recordedAt: string; breakBefore?: boolean }[];
  }[];
};

function assertWalkQuery(petId: string, dates: readonly string[]) {
  if (!petId.trim() || dates.some((date) => !isValidDate(date))) {
    throw new ApplicationError("VALIDATION", "날짜를 확인해 주세요.");
  }
}

export function assertWalkDay(petId: string, date: string) {
  assertWalkQuery(petId, [date]);
}

// 여러 날을 한꺼번에 읽는다. 한 날이 실패해도 나머지는 보여 준다.
export async function loadWalkDays(
  petId: string,
  dates: readonly string[],
  load: (date: string) => Promise<WalkDayList>,
): Promise<WalkDays> {
  assertWalkQuery(petId, dates);
  const byDate: Record<string, WalkDayList> = {};
  const failed: string[] = [];
  for (let start = 0; start < dates.length; start += 7) {
    const batch = dates.slice(start, start + 7);
    const settled = await Promise.allSettled(batch.map(load));
    settled.forEach((result, index) => {
      if (result.status === "fulfilled") byDate[batch[index]] = result.value;
      else failed.push(batch[index]);
    });
  }
  return { byDate, failed };
}

async function requestDay(http: ApiClient, petId: string, date: string): Promise<WalkDayList> {
  const query = `petId=${encodeURIComponent(petId)}&date=${encodeURIComponent(date)}`;
  const result = await http.get<WalksDto>(`/maps/walks?${query}`);
  return {
    walks: result.walks.map((walk) => ({
      walkId: String(walk.walkId),
      startedAt: walk.startedAt,
      ...(typeof walk.activeSeconds === "number" && Number.isSafeInteger(walk.activeSeconds) && walk.activeSeconds >= 0 ? { activeSeconds: walk.activeSeconds } : {}),
      endedAt: walk.endedAt,
      status: walk.status,
      points: walk.points.map((point) => ({
        latitude: point.latitude,
        longitude: point.longitude,
        recordedAt: point.recordedAt,
        ...(point.breakBefore ? { breakBefore: true } : {}),
      })),
    })),
    sample: false,
  };
}

export function createWalkHistoryApi(http: ApiClient) {
  return {
    async listDay(petId: string, date: string): Promise<WalkDayList> {
      assertWalkDay(petId, date);
      return requestDay(http, petId, date);
    },

    listDays(petId: string, dates: readonly string[]): Promise<WalkDays> {
      return loadWalkDays(petId, dates, (date) => requestDay(http, petId, date));
    },

    // 산책 기록 하나를 지운다(#967-S11). 서버가 좌표·활동·사진을 함께 지운다
    async deleteWalk(walkId: string): Promise<void> {
      if (!/^[1-9]\d*$/.test(walkId)) throw new ApplicationError("VALIDATION", "산책 기록을 확인해 주세요.");
      await http.delete(`/maps/walks/${walkId}`);
    },

    // 공유 카드의 지도 바탕(#979-R5). 받지 못하면 null이다
    loadShareMap(walkId: string) {
      return loadShareMap(walkId);
    },
  };
}
