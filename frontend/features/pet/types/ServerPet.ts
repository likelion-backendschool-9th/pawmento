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
  status: "unselected" | "loading" | "ready" | "forbidden" | "missing" | "error" | "session-lost";
  pet: ServerPet | null;
  requestedId: string | null;
};
