package com.pawmento.pet.application.port.in;

import java.util.List;

public interface ListAccessiblePetsUseCase {
    List<AccessiblePetResult> list(ListAccessiblePetsQuery query);
}
