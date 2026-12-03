import { normalizePetKindQuery, PET_KIND_OPTIONS, type PetKindChoice } from "../types/petSpecies.ts";

export function petKindOptions(query: string) {
  const { text, customSpeciesName } = normalizePetKindQuery(query);
  const choices = PET_KIND_OPTIONS.filter(({ label }) => label.includes(text));
  const options: PetKindChoice[] = [...choices];
  if (customSpeciesName && !choices.some(({ label }) => label === customSpeciesName)) {
    options.push({ species: "CUSTOM", label: customSpeciesName, customSpeciesName });
  }
  return { options, noMatch: choices.length === 0 };
}
