package com.pawmento.pet.application.port.out;

import java.util.List;
import com.pawmento.pet.domain.Pet;

public interface LoadPetsByIdsPort {
    List<Pet> findByIds(List<Long> petIds);
}
