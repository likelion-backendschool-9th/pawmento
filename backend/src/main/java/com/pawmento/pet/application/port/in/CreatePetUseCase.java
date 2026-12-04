package com.pawmento.pet.application.port.in;

public interface CreatePetUseCase {

	PetResult create(CreatePetCommand command);

	RegistrationResult registerWithPhoto(CreatePetCommand command, Long assetId);

	record RegistrationResult(PetResult pet, boolean created) {
	}

}
