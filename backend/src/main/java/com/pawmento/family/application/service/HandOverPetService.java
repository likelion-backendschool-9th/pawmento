package com.pawmento.family.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.HandOverPetUseCase;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesByIssuerPort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class HandOverPetService implements HandOverPetUseCase {

	private final LoadPetFamilyMemberPort family;
	private final DeletePetFamilyMemberPort memberships;
	private final DeletePetInviteCodesByIssuerPort issuerInvites;
	private final DeletePetInviteCodesPort petInvites;

	@Override
	public Optional<Long> prepareEarliestFamily(Long petId, Long previousOwnerId) {
		var members = family.loadByPetId(petId);
		if (members.isEmpty()) {
			return Optional.empty();
		}
		Long heir = members.getFirst().getMemberId();
		if (!memberships.delete(petId, heir)) {
			throw new InvalidPetHandOverException();
		}
		issuerInvites.deleteByIssuer(petId, previousOwnerId);
		return Optional.of(heir);
	}

	@Override
	public void clearInvites(Long petId) {
		petInvites.deleteAllForPet(petId);
	}
}
