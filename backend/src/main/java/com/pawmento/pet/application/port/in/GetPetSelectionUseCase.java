package com.pawmento.pet.application.port.in;

public interface GetPetSelectionUseCase {
  GetPetSelectionResult get(GetPetSelectionQuery query);
}
