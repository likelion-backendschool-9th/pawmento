package com.pawmento.community.adapter.out.pet;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.CheckAccessiblePetPort;
import com.pawmento.pet.application.port.in.ListAccessiblePetsQuery;
import com.pawmento.pet.application.port.in.ListAccessiblePetsUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CommunityPetAccessAdapter implements CheckAccessiblePetPort {

	private final ListAccessiblePetsUseCase listAccessiblePets;

	@Override
	public boolean hasAccessiblePet(Long memberId) {
		return !listAccessiblePets.list(new ListAccessiblePetsQuery(memberId)).isEmpty();
	}

}
