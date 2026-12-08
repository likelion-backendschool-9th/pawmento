package com.pawmento.pet.application.port.out;

public interface LoadPetProfilePhotoReferencePort {

	boolean existsByProfilePhotoAssetId(Long assetId);

	long countByProfilePhotoAssetId(Long assetId);

	boolean existsByIdAndProfilePhotoAssetId(Long petId, Long assetId);

}
