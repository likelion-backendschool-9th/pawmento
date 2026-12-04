package com.pawmento.pet.application.port.out;

import java.util.Optional;

public interface PreparePetSuccessionPort {

	Optional<Long> prepareSuccession(Long petId, Long ownerId);
}
