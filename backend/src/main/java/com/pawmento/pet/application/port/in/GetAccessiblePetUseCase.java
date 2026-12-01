package com.pawmento.pet.application.port.in;

public interface GetAccessiblePetUseCase {
    AccessiblePetResult get(GetAccessiblePetQuery query);
}
