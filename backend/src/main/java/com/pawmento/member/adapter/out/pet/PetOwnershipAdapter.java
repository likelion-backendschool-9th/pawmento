package com.pawmento.member.adapter.out.pet;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.CheckOwnedPetsPort;
import com.pawmento.pet.application.port.in.ListPetsQuery;
import com.pawmento.pet.application.port.in.ListPetsUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetOwnershipAdapter implements CheckOwnedPetsPort {

	private final ListPetsUseCase listPets;

	@Override
	public boolean ownsPets(Long memberId) {
		return !listPets.list(new ListPetsQuery(memberId)).isEmpty();
	}
}
