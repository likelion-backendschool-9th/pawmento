package com.pawmento.pet.adapter.out.family;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.in.HandOverPetUseCase;
import com.pawmento.pet.application.port.out.PetFamilyRemovalPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetFamilyRemovalAdapter implements PetFamilyRemovalPort {

	private final HandOverPetUseCase family;

	@Override
	public Optional<Long> prepareSuccession(Long petId, Long ownerId) {
		return family.prepareEarliestFamily(petId, ownerId);
	}

	@Override
	public void clearInvites(Long petId) {
		family.clearInvites(petId);
	}
}
