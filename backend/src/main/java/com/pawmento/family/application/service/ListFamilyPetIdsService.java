package com.pawmento.family.application.service;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.pawmento.family.application.port.in.ListFamilyPetIdsUseCase;
import com.pawmento.family.application.port.in.ListFamilyPetIdsQuery;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListFamilyPetIdsService implements ListFamilyPetIdsUseCase {
    private final LoadPetFamilyMemberPort members;

    @Override
    @Transactional(readOnly = true)
    public List<Long> list(ListFamilyPetIdsQuery query) {
        return members.loadByMemberId(query.memberId()).stream().map(member -> member.getPetId()).distinct().toList();
    }
}
