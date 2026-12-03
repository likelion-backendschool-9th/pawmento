"use client";

import { useState, type Dispatch, type SetStateAction } from "react";
import { confirmedPetKindInput, type PetKindDraft, type PetKindField } from "../utils/petKindInput";

export function usePetKindInput<T extends PetKindDraft>(
  input: T,
  setInput: Dispatch<SetStateAction<T>>,
  onChoice?: () => void,
) {
  const [pending, setPending] = useState(false);
  const field: PetKindField = {
    value: input.species === null ? null : { species: input.species, customSpeciesName: input.customSpeciesName },
    onChange: ({ species, customSpeciesName }) => {
      setInput((previous) => ({ ...previous, species, customSpeciesName }));
      onChoice?.();
    },
    onPendingChange: setPending,
  };
  return { field, pending, confirmedInput: confirmedPetKindInput(input, pending) };
}
