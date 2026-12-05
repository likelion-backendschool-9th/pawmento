import type { PetSpecies } from "./petSpecies.ts";

export type ServerPet = {
  id: string;
  name: string;
  tag: string;
  species: PetSpecies;
  customSpeciesName?: string;
  mode: "ACTIVE" | "GARDEN";
  accessRole: "OWNER" | "FAMILY";
  birthday: string | null;
  birthYear: number | null;
  ageByYear: number | null;
  profilePhoto: null | { assetId: string; contentUrl: string; thumbnailUrl: string };
};
export type ServerPetState = {
  /** empty: 소유·가족을 합쳐 함께하는 아이가 0마리라 첫 선택(/welcome)으로 가야 한다(#626-S2) */
  status: "unselected" | "empty" | "loading" | "ready" | "forbidden" | "missing" | "error" | "session-lost";
  pet: ServerPet | null;
  requestedId: string | null;
};
