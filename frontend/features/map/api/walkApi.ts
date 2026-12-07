import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { isServerPetId, isValidWalkPoint, MAX_POINTS_PER_WALK } from "../utils/walk.ts";
import type { ActiveWalk, Walk, WalkEnd, WalkPoint, WalkPauseState, WalkStatus } from "../types/Walk.ts";

type StartDto = { walkId: number | string; startedAt: string; status: WalkStatus };
type EndDto = WalkEnd;

const conflict = (error: unknown) => error instanceof ApiError && error.status === 409;
// 위치정보 이용약관에 동의하지 않았다(#506-S15). 화면은 이 코드를 보고 동의 시트를 띄운다
const locationConsentRequired = (error: unknown) =>
  error instanceof ApiError && error.code === "LOCATION_CONSENT_REQUIRED";
const locationConsentError = () =>
  new ApplicationError("LOCATION_CONSENT_REQUIRED", "위치정보 이용약관에 동의해야 산책을 기록할 수 있어요.");

export function createWalkApi(http: ApiClient) {
  return {
    async current(petId: string, signal?: AbortSignal): Promise<ActiveWalk | null> {
      if (!isServerPetId(petId)) return null;
      const result = await http.get<StartDto & Partial<WalkPauseState> & { endedAt: string | null; points: WalkPoint[] } | undefined>(
        `/maps/walks/current?petId=${encodeURIComponent(petId)}`, signal,
      );
      if (result === undefined) return null;
      if (!result || result.status !== "IN_PROGRESS" || result.endedAt !== null ||
          !isServerPetId(String(result.walkId)) || !Number.isFinite(Date.parse(result.startedAt)) ||
          !Array.isArray(result.points) || result.points.length > MAX_POINTS_PER_WALK ||
          !result.points.every(point => point && isValidWalkPoint(point))) {
        throw new ApplicationError("INVALID_RESPONSE", "산책 상태를 확인하지 못했어요.");
      }
      return {
        walk: {
          walkId: String(result.walkId), petId, startedAt: result.startedAt,
          pauseState: result.serverTime === undefined ? undefined : {
            paused: result.paused === true,
            pauseVersion: result.pauseVersion ?? 0,
            pausedAt: result.pausedAt ?? null,
            pausedDurationSeconds: result.pausedDurationSeconds ?? 0,
            serverTime: result.serverTime,
            pauses: result.pauses,
          },
        },
        points: result.points,
        sentCount: result.points.length,
      };
    },
    setPaused(walkId: string, paused: boolean, expectedPauseVersion: number) {
      return http.put<WalkPauseState>(`/maps/walks/${encodeURIComponent(walkId)}/pause-state`, {
        paused,
        expectedPauseVersion,
      });
    },

    async start(petId: string): Promise<Walk> {
      try {
        // 서버는 petId를 정수로만 받는다
        const result = await http.post<StartDto>("/maps/walks", { petId: Number(petId) });
        return { walkId: String(result.walkId), petId, startedAt: result.startedAt };
      } catch (error) {
        if (locationConsentRequired(error)) throw locationConsentError();
        if (conflict(error)) {
          throw new ApplicationError("CONFLICT", "이미 진행 중인 산책이 있어요. 잠시 뒤에 다시 시작해 주세요.");
        }
        throw error;
      }
    },

    async addPoints(walkId: string, points: readonly WalkPoint[], drainPaused = false): Promise<void> {
      try {
        await http.post<void>(`/maps/walks/${encodeURIComponent(walkId)}/points`, {
          ...(drainPaused && { drainPaused }),
          points: points.map((point) => ({
            latitude: point.latitude,
            longitude: point.longitude,
            recordedAt: point.recordedAt,
            ...(point.breakBefore ? { breakBefore: true } : {}),
          })),
        });
      } catch (error) {
        // 산책 중에 동의를 철회했거나 약관이 바뀌었다. 좌표는 서버에 쌓이지 않는다
        if (locationConsentRequired(error)) throw locationConsentError();
        // 끝났거나 5분 넘게 좌표가 없어 중단된 산책이거나 좌표가 5,000개를 넘은 경우다
        if (conflict(error)) {
          if (error instanceof ApiError && error.code === "WALK_PAUSED") {
            throw new ApplicationError("WALK_PAUSED", error.message);
          }
          throw new ApplicationError("WALK_CLOSED", "산책이 이미 끝났거나 중단되어 더 기록할 수 없어요.");
        }
        throw error;
      }
    },

    async end(walkId: string): Promise<WalkEnd> {
      const result = await http.post<EndDto>(`/maps/walks/${encodeURIComponent(walkId)}/end`);
      return result;
    },
  };
}
