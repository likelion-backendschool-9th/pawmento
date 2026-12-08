import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { ManagedPet, RegisterPetInput } from "../types/ManagedPet.ts";
import type { Pet } from "../types/Pet.ts";
import { hasConfirmedPetSpecies, hasSupportedPetSpecies } from "../types/petSpecies.ts";
import { birthSelectionError } from "../utils/birthDateSelection.ts";

type BirthResponseFields = Pick<ManagedPet, "birthYear" | "birthMonth" | "birthPrecision" | "ageByYear">;

type ManagedPetDto = Omit<ManagedPet, keyof BirthResponseFields | "id" | "profilePhotoUrl" | "customSpeciesName"> & Partial<BirthResponseFields> & {
  customSpeciesName?: string | null;
  petId: number | string;
  profilePhoto: { thumbnailUrl: string } | null;
};

function toManagedPet(pet: ManagedPetDto): ManagedPet {
  if (!hasSupportedPetSpecies(pet.species, pet.customSpeciesName)) {
    throw new ApplicationError("INVALID_RESPONSE", "반려동물 종류를 확인하지 못했어요.");
  }
  return {
    id: String(pet.petId),
    name: pet.name,
    tag: pet.tag,
    species: pet.species,
    ...(pet.customSpeciesName != null && { customSpeciesName: pet.customSpeciesName }),
    birthday: pet.birthday,
    birthYear: pet.birthYear ?? null,
    birthMonth: pet.birthMonth ?? null,
    birthPrecision: pet.birthPrecision ?? null,
    ageByYear: pet.ageByYear ?? null,
    mode: pet.mode,
    profilePhotoUrl: pet.profilePhoto?.thumbnailUrl ?? null,
  };
}

function requiredSpeciesRequest(species: RegisterPetInput["species"] | undefined, customSpeciesName?: string) {
  if (!species || species === "OTHER" || !hasConfirmedPetSpecies(species, customSpeciesName)) {
    throw new ApplicationError("VALIDATION", "동물 종류를 선택하거나 입력한 이름을 확정해 주세요.");
  }
  return { species, ...(customSpeciesName !== undefined && { customSpeciesName }) };
}

function birthRequest(selection: string | undefined, editing: boolean) {
  if (!selection) return {};
  const error = birthSelectionError(selection);
  if (error) throw new ApplicationError("VALIDATION", error);
  if (selection.length === 10) return { birthday: selection };
  const birthYear = Number(selection.slice(0, 4));
  if (selection.length === 4) {
    return editing ? { birthYear, birthPrecision: "YEAR" } : { birthYear };
  }
  const month = { birthYear, birthMonth: Number(selection.slice(5, 7)) };
  return editing ? { ...month, birthPrecision: "MONTH" } : month;
}

function rethrowPetError(cause: unknown): never {
  if (cause instanceof ApiError) {
    switch (cause.status) {
      case 401: throw new ApplicationError("UNAUTHORIZED", cause.message);
      case 403: throw new ApplicationError("FORBIDDEN", cause.message);
      case 404: throw new ApplicationError("NOT_FOUND", cause.message);
      case 409: throw new ApplicationError("CONFLICT", cause.message);
      default: throw new ApplicationError("HTTP_ERROR", cause.message);
    }
  }
  throw cause;
}

export function createPetManagementApi(http: ApiClient) {
  return {
    async get(petId: string): Promise<ManagedPet> {
      if (!/^[1-9]\d*$/.test(petId)) {
        throw new ApplicationError("NOT_FOUND", "반려동물을 찾을 수 없어요.");
      }
      try {
        return toManagedPet(await http.get<ManagedPetDto>(`/pets/${petId}`));
      } catch (cause) {
        rethrowPetError(cause);
      }
    },

    async remove(petId: string): Promise<void> {
      if (!/^[1-9]\d*$/.test(petId)) {
        throw new ApplicationError("NOT_FOUND", "반려동물을 찾을 수 없어요.");
      }
      try {
        await http.delete(`/pets/${petId}`);
      } catch (cause) {
        rethrowPetError(cause);
      }
    },

    async edit(petId: string, changes: Partial<RegisterPetInput>): Promise<void> {
      if (!/^[1-9]\d*$/.test(petId)) {
        throw new ApplicationError("NOT_FOUND", "반려동물을 찾을 수 없어요.");
      }
      const { name, birthday, species, customSpeciesName } = changes;
      const kind = species === undefined && customSpeciesName === undefined
        ? {} : requiredSpeciesRequest(species, customSpeciesName);
      const body = { ...(name !== undefined && { name }), ...kind, ...birthRequest(birthday, true) };
      try {
        await http.patch<ManagedPetDto>(`/pets/${petId}`, body);
      } catch (cause) {
        rethrowPetError(cause);
      }
    },

    async changeMode(petId: string, mode: ManagedPet["mode"]): Promise<void> {
      if (!/^[1-9]\d*$/.test(petId)) {
        throw new ApplicationError("NOT_FOUND", "반려동물을 찾을 수 없어요.");
      }
      try {
        await http.patch<ManagedPetDto>(`/pets/${petId}/mode`, { mode });
      } catch (cause) {
        rethrowPetError(cause);
      }
    },

    async listMine(): Promise<ManagedPet[]> {
      let pets: ManagedPetDto[];
      try {
        pets = await http.get<ManagedPetDto[]>("/pets");
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 401) {
          throw new ApplicationError("UNAUTHORIZED", cause.message);
        }
        throw cause;
      }
      return pets.map(toManagedPet);
    },

    // mode는 첫 등록에서 고른 시작 공간이다. 없으면 본문에 넣지 않아 서버가 ACTIVE로 등록한다(#888-R1)
    async register(input: RegisterPetInput, profilePhotoAssetId: number, mode?: Pet["mode"]): Promise<ManagedPet> {
      const { name, species, customSpeciesName, birthday } = input;
      if (!name.trim() || name.length > 20) {
        throw new ApplicationError("VALIDATION", "이름은 1~20자로 입력해 주세요.");
      }
      if (!Number.isSafeInteger(profilePhotoAssetId) || profilePhotoAssetId <= 0) {
        throw new ApplicationError("VALIDATION", "프로필 사진을 선택해 주세요.");
      }
      const birth = birthRequest(birthday, false);
      const kind = requiredSpeciesRequest(species, customSpeciesName);

      try {
        const pet = await http.post<ManagedPetDto>("/pets", {
          name: name.trim(),
          ...kind,
          ...birth,
          profilePhotoAssetId,
          ...(mode ? { mode } : {}),
        });
        if (!pet?.petId || !pet.tag) throw new Error("반려동물 등록 응답이 비어 있습니다.");
        return toManagedPet(pet);
      } catch (cause) {
        if (cause instanceof ApiError && [401, 404, 409].includes(cause.status)) {
          rethrowPetError(cause);
        }
        if (cause instanceof ApiError && cause.status >= 400 && cause.status < 500 && cause.status !== 408) {
          throw cause;
        }
        throw new ApplicationError(
          "PET_REGISTRATION_UNCONFIRMED",
          "등록 결과를 확인하지 못했어요. 같은 사진으로 다시 시도해 주세요.",
        );
      }
    },
  };
}
