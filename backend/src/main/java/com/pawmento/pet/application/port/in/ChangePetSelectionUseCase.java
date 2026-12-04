package com.pawmento.pet.application.port.in;

public interface ChangePetSelectionUseCase {
  GetPetSelectionResult change(ChangePetSelectionCommand command);
}
