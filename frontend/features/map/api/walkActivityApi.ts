import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { WalkActivity } from "../utils/walkActivities";

type ActivityDto = {
  id: string;
  kind: string;
  latitude: number;
  longitude: number;
  recordedAt: string;
  hasPhoto: boolean;
};


export function createWalkActivityApi(http: ApiClient) {
  const path = (walkId: string) => `/maps/walks/${encodeURIComponent(walkId)}/activities`;
  return {
    async list(walkId: string): Promise<WalkActivity[]> {
      const items = await http.get<ActivityDto[]>(path(walkId));
      // 사진만 받는다. 서버가 배변·소변을 지웠지만, 배포가 엇갈려 다른 값이 와도 화면에 그리지 않는다(#979-S16)
      return items.filter(({ kind }) => kind === "PHOTO").map(({ id, latitude, longitude, recordedAt, hasPhoto }) => ({
        id, kind: "photo" as const, point: { latitude, longitude }, recordedAt,
        ...(hasPhoto && { photo: `/api/v1${path(walkId)}/${encodeURIComponent(id)}/photo` }),
      }));
    },
    async add(walkId: string, activity: WalkActivity & { id: string; recordedAt: string }) {
      await http.post<void>(path(walkId), {
        id: activity.id,
        kind: "PHOTO",
        latitude: activity.point.latitude,
        longitude: activity.point.longitude,
        recordedAt: activity.recordedAt,
        photo: activity.photo?.split(",", 2)[1],
      });
    },
  };
}
