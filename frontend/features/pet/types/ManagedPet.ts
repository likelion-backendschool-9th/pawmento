import type { Pet } from "./Pet.ts";

export type ManagedPet = Pick<Pet, "id" | "name" | "species" | "mode"> & {
  tag: string;
  breed: string | null;
  birthday: string | null;
  birthYear: number | null;
  birthMonth: number | null;
  birthPrecision: "DAY" | "MONTH" | "YEAR" | null;
  ageByYear: number | null;
  profilePhotoUrl: string | null;
};

// 폼의 birthday는 날짜, 연·월, 연도 또는 미입력을 나타내는 선택값이다.
export type RegisterPetInput = Pick<Pet, "name" | "species" | "breed" | "birthday">;
