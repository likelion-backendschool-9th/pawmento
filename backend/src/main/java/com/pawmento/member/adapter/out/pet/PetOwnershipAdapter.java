package com.pawmento.member.adapter.out.pet;

import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.LoadOwnedPetIdsPort;
import com.pawmento.pet.application.port.in.ListPetsQuery;
import com.pawmento.pet.application.port.in.ListPetsUseCase;
import com.pawmento.pet.application.port.in.PetResult;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetOwnershipAdapter implements LoadOwnedPetIdsPort {

	private final ListPetsUseCase listPets;

	// pet은 소유한 반려동물을 id 오름차순으로 돌려준다
	@Override
	public List<Long> ownedPetIds(Long memberId) {
		return listPets.list(new ListPetsQuery(memberId)).stream().map(PetResult::petId).toList();
	}

}
