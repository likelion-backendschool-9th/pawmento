package com.pawmento.pet.application.port.in;

public interface CreatePetUseCase {

	CreatePetResult create(CreatePetCommand command);
}
