import type { ApiClient } from "../../../lib/http/apiClient.ts";
import type { WalkActivity } from "../utils/walkActivities";

type ActivityDto = {
  id: string;
  kind: "STOOL" | "URINE" | "PHOTO";
  latitude: number;
  longitude: number;
  recordedAt: string;
  hasPhoto: boolean;
};

const kinds = { STOOL: "stool", URINE: "urine", PHOTO: "photo" } as const;
const serverKinds = { stool: "STOOL", urine: "URINE", photo: "PHOTO" } as const;

export function createWalkActivityApi(http: ApiClient) {
  const path = (walkId: string) => `/maps/walks/${encodeURIComponent(walkId)}/activities`;
  return {
    async list(walkId: string): Promise<WalkActivity[]> {
      const items = await http.get<ActivityDto[]>(path(walkId));
      return items.map(({ id, kind, latitude, longitude, recordedAt, hasPhoto }) => ({
        id, kind: kinds[kind], point: { latitude, longitude }, recordedAt,
        ...(hasPhoto && { photo: `/api/v1${path(walkId)}/${encodeURIComponent(id)}/photo` }),
      }));
    },
    async add(walkId: string, activity: WalkActivity & { id: string; recordedAt: string }) {
      await http.post<void>(path(walkId), {
        id: activity.id,
        kind: serverKinds[activity.kind],
        latitude: activity.point.latitude,
        longitude: activity.point.longitude,
        recordedAt: activity.recordedAt,
        photo: activity.photo?.split(",", 2)[1],
      });
    },
  };
}
