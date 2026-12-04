package com.pawmento.pet.adapter.in.web;

import com.pawmento.pet.application.port.in.GetPetSelectionResult;

public record PetSelectionResponse(Long petId, long version) {
  static PetSelectionResponse from(GetPetSelectionResult result) {
    return new PetSelectionResponse(result.petId(), result.version());
  }
}
