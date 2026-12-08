package com.pawmento.pet.adapter.out.map;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.in.LockPetOpenWalkUseCase;
import com.pawmento.pet.application.port.out.PetOpenWalkPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetOpenWalkAdapter implements PetOpenWalkPort {

	private final LockPetOpenWalkUseCase walks;

	@Override
	public boolean lockAndHasOpenWalk(Long petId) {
		return walks.lockAndHasOpenWalk(petId);
	}

}
