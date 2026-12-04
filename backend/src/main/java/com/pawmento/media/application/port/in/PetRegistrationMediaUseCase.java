package com.pawmento.media.application.port.in;

public interface PetRegistrationMediaUseCase {

  /** 자산을 잠근 뒤, 같은 업로더에게 이미 소비된 등록용 자산이면 연결된 반려동물 ID를 반환한다. */
  Long lockForRegistration(Long memberId, Long assetId);

  void attachToNewPet(Long memberId, Long assetId, Long petId);
}
