package com.pawmento.pet.application.port.out;

public interface AttachPetRegistrationPhotoPort {

	void attachToNewPet(Long memberId, Long assetId, Long petId);
}
