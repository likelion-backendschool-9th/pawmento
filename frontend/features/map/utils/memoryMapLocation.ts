import type { PlaceRepository } from "../types/Place.ts";
import type { LocationFix } from "./myLocationController.ts";
import { reportNearMe } from "./nearMeUsage.ts";

// 추억 지도의 "내 위치" 안내를 본 표시. 안내에 이용 기록을 따로 알리므로 정보 지도와 다른 이름을 쓴다(#967-S12)
export const MEMORY_LOCATION_INTRO_KEY = "pawmento.memory-location-intro-seen";

// 추억 지도에서 위치를 읽었을 때 할 일(#967-S4, S13). 읽은 그 순간 위치정보 이용 확인자료용 요청을 핀 조회와 따로
// 한 번 보내고(#510-S5와 같은 reportNearMe), 지도를 그 위치로 옮긴다. 손으로 옮긴 핀 조회에는 표시를 붙이지 않는다
export function memoryMapFix(
  places: Pick<PlaceRepository, "list">,
  fix: LocationFix,
  show: (fix: LocationFix) => void,
): void {
  void reportNearMe(places, fix.point);
  show(fix);
}
