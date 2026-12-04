package com.pawmento.pet.application.port.out;

import com.pawmento.pet.domain.PetSelection;

public interface PetSelectionPort {
  PetSelection find(Long memberId);
  PetSelection lock(Long memberId);
  PetSelection save(Long memberId, Long petId, long expectedVersion);
}
