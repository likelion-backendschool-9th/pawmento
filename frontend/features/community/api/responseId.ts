import { ApplicationError } from "../../../lib/application/ApplicationError.ts";

// JSON 숫자로 받은 서버의 Long id가 안전한 정수 범위를 벗어나면 반올림된 id를 쓰지 않는다(#257 리뷰).
export function toId(value: unknown, label: string): string {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 1) {
    throw new ApplicationError("INVALID_RESPONSE", `서버가 보낸 ${label}를 읽을 수 없어요.`);
  }
  return String(value);
}

export function toNullableId(value: unknown, label: string): string | null {
  return value === null ? null : toId(value, label);
}
