package com.pawmento.pet.adapter.out.family;

import java.util.List;
import org.springframework.stereotype.Component;
import com.pawmento.family.application.port.in.CheckPetAccessQuery;
import com.pawmento.family.application.port.in.CheckPetAccessUseCase;
import com.pawmento.family.application.port.in.ListFamilyPetIdsUseCase;
import com.pawmento.family.application.port.in.ListFamilyPetIdsQuery;
import com.pawmento.pet.application.port.out.LoadPetFamilyMembershipPort;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class PetFamilyMembershipAdapter implements LoadPetFamilyMembershipPort {
    private final ListFamilyPetIdsUseCase familyPetIds;
    private final CheckPetAccessUseCase checkPetAccess;

    @Override
    public List<Long> findPetIds(Long memberId) {
        return familyPetIds.list(new ListFamilyPetIdsQuery(memberId));
    }

    @Override
    public boolean exists(Long petId, Long memberId) {
        return "FAMILY".equals(checkPetAccess.check(new CheckPetAccessQuery(petId, memberId)).role());
    }
}
