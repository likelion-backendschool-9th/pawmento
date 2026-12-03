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
export type LegacyPetSpecies = "DOG" | "CAT" | "OTHER";

export function isLegacyPetSpecies(species: PetSpecies): species is LegacyPetSpecies {
  return species === "DOG" || species === "CAT" || species === "OTHER";
}

export function hasSupportedPetSpecies(species: string, customName: string | null | undefined): boolean {
  if (species === "CUSTOM") {
    return typeof customName === "string" && customName.trim() !== ""
      && [...customName].length <= 100 && !/[\p{Cc}\p{Zl}\p{Zp}]/u.test(customName);
  }
  return Object.hasOwn(names, species) && customName == null;
}

export function serverPetSpeciesName(pet: { species: PetSpecies; customSpeciesName?: string | null }) {
  return pet.species === "CUSTOM" ? pet.customSpeciesName ?? "" : names[pet.species];
}
