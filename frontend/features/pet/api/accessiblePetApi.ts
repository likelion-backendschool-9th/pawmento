import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { isCalendarDate } from "../../../lib/calendar.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { ServerPet } from "../types/ServerPet.ts";
import { hasSupportedPetSpecies } from "../types/petSpecies.ts";

type Dto = Omit<ServerPet, "id" | "profilePhoto" | "customSpeciesName"> & {
  customSpeciesName?: string | null;
  petId: number;
  profilePhoto: null | { assetId: number; contentUrl: string; thumbnailUrl: string };
};
const invalid = (): never => { throw new ApplicationError("INVALID_RESPONSE", "반려동물 정보를 확인하지 못했어요."); };
function id(value: number): string {
  if (!Number.isSafeInteger(value) || value <= 0) return invalid();
  return String(value);
}
function map(dto: Dto): ServerPet {
  if (!dto || typeof dto.name !== "string" || typeof dto.tag !== "string" ||
      !hasSupportedPetSpecies(dto.species, dto.customSpeciesName) || !["ACTIVE", "GARDEN"].includes(dto.mode) ||
      !["OWNER", "FAMILY"].includes(dto.accessRole) ||
      (dto.birthday !== null && !isCalendarDate(dto.birthday)) ||
      (dto.birthYear !== null && !Number.isSafeInteger(dto.birthYear)) ||
      (dto.ageByYear !== null && (!Number.isSafeInteger(dto.ageByYear) || dto.ageByYear < 0))) return invalid();
  const petId = id(dto.petId);
  let photo: ServerPet["profilePhoto"] = null;
  if (dto.profilePhoto !== null) {
    // 소유자와 가족 모두 같은 인증 사진 주소를 받는다 (#916)
    if (!dto.profilePhoto) return invalid();
    const assetId = id(dto.profilePhoto.assetId);
    const path = `/api/v1/pets/${petId}/profile-photo/${assetId}`;
    if (dto.profilePhoto.contentUrl !== path + "/content" || dto.profilePhoto.thumbnailUrl !== path + "/thumbnail") return invalid();
    photo = { ...dto.profilePhoto, assetId };
  }
  return { id: petId, name: dto.name, tag: dto.tag, species: dto.species, mode: dto.mode,
    ...(dto.customSpeciesName != null && { customSpeciesName: dto.customSpeciesName }),
    accessRole: dto.accessRole, birthday: dto.birthday, birthYear: dto.birthYear, ageByYear: dto.ageByYear, profilePhoto: photo };
}
export function createAccessiblePetApi(http: ApiClient) {
  async function read<T>(path: string): Promise<T> {
    try { return await http.get<T>(path); }
    catch (cause) {
      if (cause instanceof ApiError) {
        const code = cause.status === 401 ? "UNAUTHORIZED" : cause.status === 403 ? "FORBIDDEN" : cause.status === 404 ? "NOT_FOUND" : "REQUEST_FAILED";
        throw new ApplicationError(code, cause.message);
      }
      throw cause;
    }
  }
  return {
    async list(): Promise<ServerPet[]> {
      const dto = await read<Dto[]>("/pets/accessible");
      if (!Array.isArray(dto)) return invalid();
      const pets = dto.map(map);
      if (new Set(pets.map((pet) => pet.id)).size !== pets.length) return invalid();
      return pets;
    },
    async get(petId: string): Promise<ServerPet> {
      if (!/^[1-9]\d*$/.test(petId)) throw new ApplicationError("VALIDATION", "올바른 반려동물 ID가 필요해요.");
      const pet = map(await read<Dto>(`/pets/accessible/${petId}`));
      if (pet.id !== petId) return invalid();
      return pet;
    },
  };
}
