package com.pawmento.pet.application.port.out;

public interface LockPetSelectionMemberPort {
  void requireActive(Long memberId);
}
