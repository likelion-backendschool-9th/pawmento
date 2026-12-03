import type { PetKindChoice, PetKindValue, PetSpecies } from "../types/petSpecies.ts";

export type PetKindDraft<T extends PetKindValue = PetKindValue> = Omit<T, "species"> & {
  species: PetSpecies | null;
};

export type PetKindField = {
  value: PetKindValue | null;
  onChange: (value: PetKindChoice) => void;
  onPendingChange: (pending: boolean) => void;
};

export function confirmedPetKindInput<T extends PetKindDraft>(input: T, pending: boolean): (T & PetKindValue) | null {
  if (input.species === null || pending) return null;
  return { ...input, species: input.species };
}
