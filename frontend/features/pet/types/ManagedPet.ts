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

export type RegisterPetInput = Pick<Pet, "name" | "species" | "breed" | "birthday">;
