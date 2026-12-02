import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

export function inputId(value: number | string): string {
  if ((typeof value !== "string" && typeof value !== "number") || (typeof value === "number" && !Number.isSafeInteger(value)) || !/^[1-9]\d*$/.test(String(value)))
    throw new ApplicationError("VALIDATION", "올바른 반려동물·일기 ID가 필요해요.");
  return String(value);
}
export function jsonId(value: string) {
  const id = Number(inputId(value));
  if (!Number.isSafeInteger(id)) throw new ApplicationError("VALIDATION", "ID를 안전하게 전송할 수 없어요.");
  return id;
}
export function versionValue(value: number) {
  if (!Number.isSafeInteger(value) || value < 0) throw new ApplicationError("VALIDATION", "기록을 다시 확인해 주세요.");
  return value;
}
export function attachmentValues(ids: string[]): number[] {
  if (!Array.isArray(ids) || ids.length > 5)
    throw new ApplicationError("VALIDATION", "첨부 파일을 확인해 주세요.");
  // map은 빈 칸을 건너뛰므로 길이만큼 모든 인덱스의 ID를 확인한다.
  const values = Array.from({ length: ids.length }, (_, index) => jsonId(ids[index]));
  if (new Set(values).size !== values.length) throw new ApplicationError("VALIDATION", "첨부 파일을 확인해 주세요.");
  return values;
}
