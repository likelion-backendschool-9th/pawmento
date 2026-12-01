package com.pawmento.pet.application.port.out;

import java.util.List;

public interface LoadPetFamilyMembershipPort {
    List<Long> findPetIds(Long memberId);
    boolean exists(Long petId, Long memberId);
}
