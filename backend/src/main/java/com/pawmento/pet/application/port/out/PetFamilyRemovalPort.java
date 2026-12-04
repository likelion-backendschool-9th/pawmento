package com.pawmento.pet.application.port.out;

import java.util.Optional;

public interface PetFamilyRemovalPort {

	Optional<Long> prepareSuccession(Long petId, Long ownerId);

	void clearInvites(Long petId);
}
