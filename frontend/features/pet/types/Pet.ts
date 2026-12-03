import type { PetSpecies } from "./petSpecies.ts";

export type Pet = {
  id: string;
  ownerId?: string;
  accessRole?: "OWNER" | "EDITOR" | "VIEWER";
  name: string;
  species: PetSpecies;
  customSpeciesName?: string;
  // 기준 목록에 명시적으로 대응하지 않는 기존 데모의 세부 종류를 보존한다.
  speciesDetail?: string;
  breed: string;
  birthday: string;
  // 데모 전용 부분 출생 정보(YYYY 또는 YYYY-MM). 서버 birthday에는 전송하지 않는다.
  birthDatePreview?: string;
  photoUrl: string;
  mode: "ACTIVE" | "GARDEN";
};
export type PetInput = Pick<
  Pet,
  "name" | "species" | "speciesDetail" | "customSpeciesName" | "breed" | "birthday" | "birthDatePreview" | "photoUrl"
>;
