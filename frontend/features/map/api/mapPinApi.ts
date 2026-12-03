import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { MapBounds } from "../types/MapBounds.ts";
import type { MapPinList, MapPinOptions } from "../types/MapPin.ts";
import { clampBounds, isValidBounds } from "../utils/mapBounds.ts";

type PinsDto = {
  pins: {
    diaryId: number | string;
    latitude: number;
    longitude: number;
    placeName: string | null;
  }[];
  truncated: boolean;
};

// 서버는 영역 값을 십진수 문자열로만 받는다. toFixed는 지수 표기(1e-7)를 만들지 않아 항상 그 모양이다.
const decimal = (value: number) => value.toFixed(6);

export function checkedMapArea(petId: string, bounds: MapBounds): MapBounds {
  const area = clampBounds(bounds);
  if (!petId.trim() || !isValidBounds(area)) {
    throw new ApplicationError("VALIDATION", "지도 영역을 확인해 주세요.");
  }
  return area;
}

export function createMapPinApi(http: ApiClient) {
  return {
    failure: mapPinFailure,
    async listPins(petId: string, bounds: MapBounds, _options?: MapPinOptions, signal?: AbortSignal): Promise<MapPinList> {
      const area = checkedMapArea(petId, bounds);
      if (!/^[1-9]\d*$/.test(petId)) throw new ApplicationError("VALIDATION", "반려동물 정보를 확인해 주세요.");
      const query = [
        `petId=${encodeURIComponent(petId)}`,
        `minLatitude=${decimal(area.minLatitude)}`,
        `minLongitude=${decimal(area.minLongitude)}`,
        `maxLatitude=${decimal(area.maxLatitude)}`,
        `maxLongitude=${decimal(area.maxLongitude)}`,
      ].join("&");
      const result = await http.get<PinsDto>(`/maps/pins?${query}`, signal);
      const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "지도 응답을 확인하지 못했어요."); };
      if (!result || !Array.isArray(result.pins) || typeof result.truncated !== "boolean") return invalid();
      const ids = new Set<string>();
      return {
        pins: result.pins.map((pin) => {
          if (!pin || (typeof pin.diaryId !== "string" && typeof pin.diaryId !== "number") || (typeof pin.diaryId === "number" && !Number.isSafeInteger(pin.diaryId)) || !/^[1-9]\d*$/.test(String(pin.diaryId)) || !Number.isFinite(pin.latitude) || Math.abs(pin.latitude) > 90 || !Number.isFinite(pin.longitude) || Math.abs(pin.longitude) > 180 || (pin.placeName !== null && typeof pin.placeName !== "string")) return invalid();
          const diaryId = String(pin.diaryId);
          if (ids.has(diaryId)) return invalid();
          ids.add(diaryId);
          return { diaryId, latitude: pin.latitude, longitude: pin.longitude, placeName: pin.placeName };
        }),
        truncated: result.truncated,
        sample: false,
      };
    },
  };
}

export function mapPinFailure(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.status === 401) return "session-lost";
    if (cause.status === 403) return "pet-access-lost";
    if (cause.status === 404) return "missing";
  }
  return "request-failed";
}
