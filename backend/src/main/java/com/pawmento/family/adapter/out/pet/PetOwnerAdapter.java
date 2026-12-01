package com.pawmento.family.adapter.out.pet;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.out.ChangePetOwnerPort;
import com.pawmento.family.application.port.out.ListOwnedPetIdsPort;
import com.pawmento.family.application.port.out.LoadPetOwnerPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.pet.application.port.in.ChangePetOwnerCommand;
import com.pawmento.pet.application.port.in.ChangePetOwnerUseCase;
import com.pawmento.pet.application.port.in.GetPetOwnerQuery;
import com.pawmento.pet.application.port.in.GetPetOwnerResult;
import com.pawmento.pet.application.port.in.GetPetOwnerUseCase;
import com.pawmento.pet.application.port.in.ListPetsQuery;
import com.pawmento.pet.application.port.in.ListPetsUseCase;
import com.pawmento.pet.application.port.in.LockPetOwnerQuery;
import com.pawmento.pet.application.port.in.LockPetOwnerUseCase;
import com.pawmento.pet.application.port.in.PetResult;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PetOwnerAdapter implements LoadPetOwnerPort, LockPetOwnerPort, ListOwnedPetIdsPort, ChangePetOwnerPort {

    private final GetPetOwnerUseCase getPetOwner;

    private final LockPetOwnerUseCase lockPetOwner;

    private final ListPetsUseCase listPets;

    private final ChangePetOwnerUseCase changePetOwner;

    @Override
    public Optional<Long> loadOwnerId(Long petId) {
        return getPetOwner.get(new GetPetOwnerQuery(petId)).map(GetPetOwnerResult::ownerMemberId);
    }

    @Override
    public Optional<Long> lockOwnerId(Long petId) {
        return lockPetOwner.lock(new LockPetOwnerQuery(petId)).map(GetPetOwnerResult::ownerMemberId);
    }

    @Override
    public List<Long> listOwnedPetIds(Long memberId) {
        return listPets.list(new ListPetsQuery(memberId)).stream().map(PetResult::petId).toList();
    }

    @Override
    public void changeOwner(Long petId, Long currentOwnerId, Long newOwnerId) {
        changePetOwner.changeOwner(new ChangePetOwnerCommand(petId, currentOwnerId, newOwnerId));
    }

}
