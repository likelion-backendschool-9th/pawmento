package com.pawmento.pet.application.service;

import com.pawmento.pet.application.exception.PetAccessDeniedException;
import com.pawmento.pet.application.exception.PetSelectionConflictException;
import com.pawmento.pet.application.exception.PetNotFoundException;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.pet.application.port.out.*;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PetSelectionService implements GetPetSelectionUseCase, ChangePetSelectionUseCase {
  private final PetSelectionPort selections;
  private final LoadPetPort pets;
  private final LockPetPort petLocks;
  private final LoadPetFamilyMembershipPort family;
  private final LockPetSelectionMemberPort members;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public GetPetSelectionResult get(GetPetSelectionQuery query) {
    Long memberId = query.memberId();
    var selection = selections.find(memberId);
    if (selection.petId() == null) return new GetPetSelectionResult(null, selection.version());
    var pet = pets.findById(selection.petId()).orElse(null);
    // 이탈한 가족의 과거 선택을 유효한 프로필로 반환하거나 GET에서 새 선택으로 저장하지 않는다.
    return new GetPetSelectionResult(pet != null && PetAccess.canAccess(pet, memberId, family) ? pet.getId() : null,
        selection.version());
  }

  @Override
  @Transactional
  public GetPetSelectionResult change(ChangePetSelectionCommand command) {
    members.requireActive(command.memberId());
    var pet = petLocks.lock(command.petId()).orElseThrow(PetNotFoundException::new);
    if (!PetAccess.canAccess(pet, command.memberId(), family)) throw new PetAccessDeniedException();
    var current = selections.lock(command.memberId());
    if (!current.hasVersion(command.version())) throw new PetSelectionConflictException();
    if (Objects.equals(current.petId(), command.petId()))
      return new GetPetSelectionResult(current.petId(), current.version());
    var saved = selections.save(command.memberId(), command.petId());
    return new GetPetSelectionResult(saved.petId(), saved.version());
  }
}
