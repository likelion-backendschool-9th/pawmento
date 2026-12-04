package com.pawmento.pet.application.port.out;

public interface LockPetRegistrationPhotoPort {

	Long lockForRegistration(Long memberId, Long assetId);
}
