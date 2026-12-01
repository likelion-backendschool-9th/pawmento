package com.pawmento.pet.adapter.in.web;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.pawmento.global.security.LoginMember;
import com.pawmento.pet.application.port.in.GetAccessiblePetQuery;
import com.pawmento.pet.application.port.in.GetAccessiblePetUseCase;
import com.pawmento.pet.application.port.in.ListAccessiblePetsQuery;
import com.pawmento.pet.application.port.in.ListAccessiblePetsUseCase;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/pets/accessible")
@RequiredArgsConstructor
public class AccessiblePetController {
    private final ListAccessiblePetsUseCase listPets;
    private final GetAccessiblePetUseCase getPet;

    @GetMapping
    List<AccessiblePetResponse> list(@LoginMember Long memberId) {
        return listPets.list(new ListAccessiblePetsQuery(memberId)).stream().map(AccessiblePetResponse::from).toList();
    }

    @GetMapping("/{petId}")
    AccessiblePetResponse get(@LoginMember Long memberId, @PathVariable Long petId) {
        return AccessiblePetResponse.from(getPet.get(new GetAccessiblePetQuery(memberId, petId)));
    }
}
