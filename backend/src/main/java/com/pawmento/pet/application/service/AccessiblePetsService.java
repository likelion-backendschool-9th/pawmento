package com.pawmento.pet.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.pawmento.pet.application.exception.PetAccessDeniedException;
import com.pawmento.pet.application.exception.PetNotFoundException;
import com.pawmento.pet.application.port.in.AccessiblePetResult;
import com.pawmento.pet.application.port.in.GetAccessiblePetQuery;
import com.pawmento.pet.application.port.in.GetAccessiblePetUseCase;
import com.pawmento.pet.application.port.in.ListAccessiblePetsQuery;
import com.pawmento.pet.application.port.in.ListAccessiblePetsUseCase;
import com.pawmento.pet.application.port.out.LoadPetFamilyMembershipPort;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.LoadPetsByIdsPort;
import com.pawmento.pet.domain.Pet;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AccessiblePetsService implements ListAccessiblePetsUseCase, GetAccessiblePetUseCase {
    private final LoadPetPort pets;
    private final LoadPetsByIdsPort petsByIds;
    private final LoadPetFamilyMembershipPort family;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<AccessiblePetResult> list(ListAccessiblePetsQuery query) {
        // 관계와 프로필을 같은 읽기 스냅샷에서 조회한다. 이탈/이전은 다음 요청에 반영된다.
        var result = new TreeMap<Long, Pet>();
        for (Pet pet : pets.findByOwnerMemberId(query.memberId())) result.put(pet.getId(), pet);
        List<Long> familyPetIds = family.findPetIds(query.memberId());
        if (!familyPetIds.isEmpty()) {
            for (Pet pet : petsByIds.findByIds(familyPetIds)) result.put(pet.getId(), pet);
        }
        LocalDate today = PetDates.today(clock);
        return result.values().stream().map(pet -> AccessiblePetResult.from(pet, query.memberId(), today)).toList();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccessiblePetResult get(GetAccessiblePetQuery query) {
        Pet pet = pets.findById(query.petId()).orElseThrow(PetNotFoundException::new);
        if (!pet.getOwnerMemberId().equals(query.memberId()) && !family.exists(query.petId(), query.memberId())) {
            throw new PetAccessDeniedException();
        }
        return AccessiblePetResult.from(pet, query.memberId(), PetDates.today(clock));
    }
}
