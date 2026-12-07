import type { MapPoint } from "../types/MapBounds.ts";
import type { PlaceRepository } from "../types/Place.ts";
import { boundsAround, NEARBY_FIT_METERS } from "./nearby.ts";

// 내 위치를 읽은 그 순간 서버에 한 번 알린다(#510-S5). 화면의 장소 요청과 따로 보내서, 지도가 움직이지 않거나
// 종류를 모두 껐거나 시·구 단계로 가도 빠지지 않고, 손으로 옮긴 요청에는 붙지 않는다(#857 리뷰).
// 종류를 보내지 않아 서버에 항상 묻는다. 실패하면 한 번 더 보낸다. 서버는 같은 날 같은 내용을 한 줄로 남긴다
export async function reportNearMe(
  repository: Pick<PlaceRepository, "list">,
  point: MapPoint,
): Promise<boolean> {
  const bounds = boundsAround(point, NEARBY_FIT_METERS);
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      await repository.list(bounds, { nearMe: true });
      return true;
    } catch {
      // 한 번만 다시 보낸다
    }
  }
  return false;
}
