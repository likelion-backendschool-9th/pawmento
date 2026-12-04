package com.pawmento.pet.application.port.out;

import com.pawmento.pet.domain.PetSelection;

public interface PetSelectionPort {
  PetSelection find(Long memberId);
  PetSelection lock(Long memberId);
  // version 비교는 호출하는 서비스가 lock 결과로 끝낸 뒤 부른다. 여기서는 저장만 한다
  PetSelection save(Long memberId, Long petId);
}
