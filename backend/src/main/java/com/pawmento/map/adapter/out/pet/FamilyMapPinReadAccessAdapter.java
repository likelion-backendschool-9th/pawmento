package com.pawmento.map.adapter.out.pet;

import com.pawmento.family.application.port.in.CheckPetAccessQuery;
import com.pawmento.family.application.port.in.CheckPetAccessUseCase;
import com.pawmento.map.application.exception.MapPinAccessDeniedException;
import com.pawmento.map.application.exception.MapPinPetNotFoundException;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import com.pawmento.pet.application.port.in.GetPetOwnerQuery;
import com.pawmento.pet.application.port.in.GetPetOwnerUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class FamilyMapPinReadAccessAdapter implements CheckMapPinReadAccessPort {
  private final GetPetOwnerUseCase owners;
  private final CheckPetAccessUseCase family;

  @Override
  public void requireAccess(Long memberId, Long petId) {
    owners.get(new GetPetOwnerQuery(petId)).orElseThrow(MapPinPetNotFoundException::new);
    if (!family.check(new CheckPetAccessQuery(petId, memberId)).canRecord())
      throw new MapPinAccessDeniedException();
  }
}
