import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { EditPetProfileInput, ManagedPet } from "../types/ManagedPet.ts";

export function profileInput(pet: ManagedPet): EditPetProfileInput {
  let birthday = pet.birthday ?? "";
  if (!birthday && pet.birthYear !== null) {
    const year = String(pet.birthYear);
    birthday = pet.birthPrecision === "MONTH" && pet.birthMonth !== null
      ? `${year}-${String(pet.birthMonth).padStart(2, "0")}`
      : year;
  }
  return {
    name: pet.name,
    species: pet.species,
    ...(pet.customSpeciesName !== undefined && { customSpeciesName: pet.customSpeciesName }),
    breed: pet.breed ?? "",
    birthday,
  };
}

function sameSpecies(first: EditPetProfileInput, second: EditPetProfileInput) {
  return first.species === second.species && first.customSpeciesName === second.customSpeciesName;
}

export function profileChanges(original: EditPetProfileInput, input: EditPetProfileInput) {
  const name = input.name.trim();
  const breed = input.breed.trim();
  if (!name) {
    throw new ApplicationError("VALIDATION", "이름을 입력해 주세요.");
  }

  return {
    ...(name !== original.name && { name }),
    ...(!sameSpecies(input, original) && {
      species: input.species,
      ...(input.species === "CUSTOM" && { customSpeciesName: input.customSpeciesName }),
    }),
    ...(breed !== original.breed && { breed }),
    ...(input.birthday && input.birthday !== original.birthday && { birthday: input.birthday }),
  };
}

export function applyProfileChanges(original: EditPetProfileInput, changes: Partial<EditPetProfileInput>): EditPetProfileInput {
  const saved = { ...original, ...changes };
  if (changes.species && changes.species !== "CUSTOM") delete saved.customSpeciesName;
  return saved;
}

export function rebaseProfileInput(
  original: EditPetProfileInput,
  input: EditPetProfileInput,
  latest: EditPetProfileInput,
): EditPetProfileInput {
  const kind = sameSpecies(input, original) ? latest : input;
  return {
    name: input.name.trim() === original.name ? latest.name : input.name,
    species: kind.species,
    ...(kind.customSpeciesName !== undefined && { customSpeciesName: kind.customSpeciesName }),
    breed: input.breed.trim() === original.breed ? latest.breed : input.breed,
    birthday: !input.birthday || input.birthday === original.birthday ? latest.birthday : input.birthday,
  };
}
