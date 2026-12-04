package com.pawmento.pet.application.port.in;

public interface GetPetSelectionUseCase {
  PetSelectionResult get(Long memberId);
}
