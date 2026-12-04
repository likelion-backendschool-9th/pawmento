package com.pawmento.family.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.PreparePetSuccessionCommand;
import com.pawmento.family.application.port.in.PreparePetSuccessionResult;
import com.pawmento.family.application.port.in.PreparePetSuccessionUseCase;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesByIssuerPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PreparePetSuccessionService implements PreparePetSuccessionUseCase {

	private final LoadPetFamilyMemberPort family;
	private final DeletePetFamilyMemberPort memberships;
	private final DeletePetInviteCodesByIssuerPort issuerInvites;

	@Override
	public PreparePetSuccessionResult prepare(PreparePetSuccessionCommand command) {
		Long petId = command.petId();
		var members = family.loadByPetId(petId);
		if (members.isEmpty()) {
			return new PreparePetSuccessionResult(null);
		}
		Long heir = members.getFirst().getMemberId();
		if (!memberships.delete(petId, heir)) {
			throw new InvalidPetHandOverException();
		}
		issuerInvites.deleteByIssuer(petId, command.previousOwnerId());
		return new PreparePetSuccessionResult(heir);
	}

}
