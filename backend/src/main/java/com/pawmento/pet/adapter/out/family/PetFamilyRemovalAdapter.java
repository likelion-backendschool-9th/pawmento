package com.pawmento.pet.adapter.out.family;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.in.DeletePetInviteCodesCommand;
import com.pawmento.family.application.port.in.DeletePetInviteCodesUseCase;
import com.pawmento.family.application.port.in.PreparePetSuccessionCommand;
import com.pawmento.family.application.port.in.PreparePetSuccessionUseCase;
import com.pawmento.pet.application.port.out.DeletePetInviteCodesPort;
import com.pawmento.pet.application.port.out.PreparePetSuccessionPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetFamilyRemovalAdapter implements PreparePetSuccessionPort, DeletePetInviteCodesPort {

	private final PreparePetSuccessionUseCase succession;
	private final DeletePetInviteCodesUseCase inviteCodes;

	@Override
	public Optional<Long> prepareSuccession(Long petId, Long ownerId) {
		var result = succession.prepare(new PreparePetSuccessionCommand(petId, ownerId));
		return Optional.ofNullable(result.heirId());
	}

	@Override
	public void deleteInviteCodes(Long petId) {
		inviteCodes.delete(new DeletePetInviteCodesCommand(petId));
	}
}
