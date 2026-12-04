import type { PetKindChoice, PetKindValue, PetSpecies } from "../types/petSpecies.ts";

export type PetKindDraft<T extends PetKindValue = PetKindValue> = Omit<T, "species"> & {
  species: PetSpecies | null;
};

export type PetKindField = {
  value: PetKindValue | null;
  onChange: (value: PetKindChoice) => void;
  onPendingChange: (pending: boolean) => void;
};

// 브라우저가 조합 종료 키를 일반 Enter로 한 번 더 전달할 수 있다.
const COMPOSITION_ENTER_WINDOW_MS = 50;

export function isPetKindCompositionCommit(key: string, timeStamp: number, endedAt: number | null): boolean {
  return key === "Enter" && endedAt !== null && timeStamp - endedAt < COMPOSITION_ENTER_WINDOW_MS;
}

export function confirmedPetKindInput<T extends PetKindDraft>(input: T, pending: boolean): (T & PetKindValue) | null {
  if (input.species === null || pending) return null;
  return { ...input, species: input.species };
}
