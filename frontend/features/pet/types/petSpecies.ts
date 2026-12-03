const names = {
  DOG: "강아지",
  CAT: "고양이",
  RABBIT: "토끼",
  HAMSTER: "햄스터",
  GUINEA_PIG: "기니피그",
  HEDGEHOG: "고슴도치",
  FERRET: "페럿",
  SUGAR_GLIDER: "슈가글라이더",
  CHINCHILLA: "친칠라",
  BIRD: "새",
  TURTLE: "거북이",
  LIZARD: "도마뱀",
  CHAMELEON: "카멜레온",
  SNAKE: "뱀",
  IGUANA: "이구아나",
  FROG: "개구리",
  SALAMANDER: "도롱뇽",
  FISH: "물고기",
  OTHER: "그 외",
  CUSTOM: null,
} as const;

export type PetSpecies = keyof typeof names;
export type PetKindValue = {
  species: PetSpecies;
  customSpeciesName?: string;
};

export type PetKindChoice = Pick<PetKindValue, "customSpeciesName"> & {
  species: Exclude<PetSpecies, "OTHER">;
  label: string;
};

export const PET_KIND_OPTIONS: readonly PetKindChoice[] = (Object.keys(names) as PetSpecies[])
  .flatMap((species) => species === "OTHER" || species === "CUSTOM" ? [] : [{ species, label: names[species] }]);

const invalidNameCharacters = /[\p{Cc}\p{Zl}\p{Zp}]/u;

function hasValidNameLength(name: string): boolean {
  return [...name].length <= 100;
}

export function normalizePetKindQuery(query: string) {
  const text = query.trim();
  const customSpeciesName = text && !invalidNameCharacters.test(query) && hasValidNameLength(text) ? text : undefined;
  return { text, customSpeciesName };
}

export function hasSupportedPetSpecies(species: string, customName: string | null | undefined): boolean {
  if (species === "CUSTOM") {
    return typeof customName === "string" && /\S/u.test(customName)
      && hasValidNameLength(customName) && !invalidNameCharacters.test(customName);
  }
  return Object.hasOwn(names, species) && customName == null;
}

export function hasConfirmedPetSpecies(species: string, customName: string | undefined): boolean {
  return hasSupportedPetSpecies(species, customName) && (customName === undefined || !/^\s|\s$/u.test(customName));
}

export function serverPetSpeciesName(pet: { species: PetSpecies; customSpeciesName?: string | null }) {
  return pet.species === "CUSTOM" ? pet.customSpeciesName ?? "" : names[pet.species];
}
