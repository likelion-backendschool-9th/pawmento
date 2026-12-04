package com.pawmento.family.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.port.in.DeletePetInviteCodesCommand;
import com.pawmento.family.application.port.in.DeletePetInviteCodesUseCase;
import com.pawmento.family.application.port.out.DeletePetInviteCodesPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class DeletePetInviteCodesService implements DeletePetInviteCodesUseCase {

	private final DeletePetInviteCodesPort inviteCodes;

	@Override
	public void delete(DeletePetInviteCodesCommand command) {
		inviteCodes.deleteAllForPet(command.petId());
	}
}
