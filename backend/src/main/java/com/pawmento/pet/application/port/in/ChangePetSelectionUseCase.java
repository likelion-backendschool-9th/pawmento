package com.pawmento.pet.application.port.in;

public interface ChangePetSelectionUseCase {
  PetSelectionResult change(ChangePetSelectionCommand command);
}
