import type { Pet } from "../../pet/types/Pet.ts";
import { serverPetSpeciesName, type PetKindValue } from "../../pet/types/petSpecies.ts";

export { renderQuestion as question } from "../../question/utils/renderQuestion.ts";
export const messageOf = (cause: unknown) =>
  cause instanceof Error ? cause.message : "잠시 후 다시 시도해 주세요.";

export function petSpeciesName(pet: PetKindValue & Pick<Pet, "speciesDetail">) {
  return pet.species === "OTHER" && pet.speciesDetail ? pet.speciesDetail : serverPetSpeciesName(pet);
}
