import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { stripDiaryText } from "../utils/diaryWriteView.ts";
import type { DiaryLocation, DiaryLocationInput } from "../types/DiaryLocation.ts";
import { inputId } from "./diaryRequestValues.ts";

export const coordinate = (value: unknown, max: number): value is number => typeof value === "number" && Number.isFinite(value) && Math.abs(value) <= max;
function invalidInput(): never { throw new ApplicationError("VALIDATION", "위치 설정을 확인해 주세요."); }
function object(value: unknown): value is Record<string, unknown> { return value !== null && typeof value === "object" && !Array.isArray(value); }
export function locationValue(value: DiaryLocationInput | undefined): DiaryLocationInput | undefined {
  if (value === undefined) return undefined;
  if (!object(value) || !Object.hasOwn(value, "mode")) return invalidInput();
  const d = value as Record<string, unknown>;
  const allowed = d.mode === "MANUAL" ? ["mode", "latitude", "longitude", "placeName"] : ["mode"];
  if (Object.keys(d).some(key => !allowed.includes(key))) return invalidInput();
  if (d.mode === "NONE" || d.mode === "AUTO") return { mode: d.mode };
  if (d.mode !== "MANUAL" || !coordinate(d.latitude, 90) || !coordinate(d.longitude, 180) || (d.placeName != null && typeof d.placeName !== "string")) return invalidInput();
  const name = typeof d.placeName === "string" ? stripDiaryText(d.placeName) : null;
  if (name !== null && name.length > 255) return invalidInput();
  return { mode: "MANUAL", latitude: d.latitude === 0 ? 0 : d.latitude, longitude: d.longitude === 0 ? 0 : d.longitude, ...(Object.hasOwn(d, "placeName") ? { placeName: name || null } : {}) };
}
export function invalidLocationResponse(): never { throw new ApplicationError("INVALID_RESPONSE", "위치 응답을 확인하지 못했어요. 다시 확인해 주세요."); }
export function mapDiaryLocation(value: unknown): DiaryLocation | null {
  if (value == null) return null;
  if (!object(value) || typeof value.mode !== "string" || !["NONE", "MANUAL", "AUTO"].includes(value.mode)) return invalidLocationResponse();
  const { mode, latitude, longitude, placeName, sourceAssetId } = value;
  if (placeName !== null && (typeof placeName !== "string" || placeName.length > 255)) return invalidLocationResponse();
  let asset: string | null = null;
  if (sourceAssetId !== null) {
    if (typeof sourceAssetId !== "string" && typeof sourceAssetId !== "number") return invalidLocationResponse();
    try { asset = inputId(sourceAssetId); } catch { return invalidLocationResponse(); }
  }
  if (mode === "NONE") {
    if (latitude !== null || longitude !== null || placeName !== null || asset !== null) return invalidLocationResponse();
  } else if (mode === "AUTO" && latitude === null && longitude === null) {
    if (placeName !== null || asset !== null) return invalidLocationResponse();
  } else if (!coordinate(latitude, 90) || !coordinate(longitude, 180) || (mode === "MANUAL" && asset !== null)) return invalidLocationResponse();
  return { mode: mode as DiaryLocation["mode"], latitude: latitude as number | null, longitude: longitude as number | null, placeName: placeName as string | null, sourceAssetId: asset };
}
