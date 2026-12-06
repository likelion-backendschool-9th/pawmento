package com.pawmento.community.application.service;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.exception.PetRequiredException;
import com.pawmento.community.application.port.out.CheckAccessiblePetPort;
import com.pawmento.community.application.port.out.CheckCommunityAdminPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CommunityAccess {

	private final CheckCommunityAdminPort admins;
	private final CheckAccessiblePetPort pets;

	void requireAccess(Long memberId) {
		if (!pets.hasAccessiblePet(memberId) && !admins.isAdmin(memberId)) {
			throw new PetRequiredException();
		}
	}

}
