import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";

// 계정마다 서버에 저장한 마지막 선택(#626). petId는 UI 기본값이며 접근 권한을 뜻하지 않는다.
export type AccountPetSelection = { petId: string | null; version: number };
type Dto = { petId: number | null; version: number };

const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "마지막으로 함께한 친구를 확인하지 못했어요."); };
function map(dto: Dto): AccountPetSelection {
  if (!dto || !Number.isSafeInteger(dto.version) || dto.version < 0) return invalid();
  if (dto.petId === null) return { petId: null, version: dto.version };
  if (!Number.isSafeInteger(dto.petId) || dto.petId <= 0) return invalid();
  return { petId: String(dto.petId), version: dto.version };
}
function failure(cause: unknown): never {
  if (cause instanceof ApiError) {
    const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN" : cause.status === 404 ? "NOT_FOUND" :
      cause.status === 409 ? "CONFLICT" : "REQUEST_FAILED";
    throw new ApplicationError(code, cause.message);
  }
  throw cause;
}
export function createPetSelectionApi(http: ApiClient) {
  return {
    async get(): Promise<AccountPetSelection> {
      try { return map(await http.get<Dto>("/pets/selection")); } catch (cause) { return failure(cause); }
    },
    async put(petId: string, version: number): Promise<AccountPetSelection> {
      if (!/^[1-9]\d*$/.test(petId) || !Number.isSafeInteger(Number(petId)) || !Number.isSafeInteger(version) || version < 0)
        throw new ApplicationError("VALIDATION", "올바른 반려동물 선택이 필요해요.");
      let saved: AccountPetSelection;
      try { saved = map(await http.put<Dto>("/pets/selection", { petId: Number(petId), version })); } catch (cause) { return failure(cause); }
      if (saved.petId !== petId) return invalid();
      return saved;
    },
  };
}
