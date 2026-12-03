package com.pawmento.pet.adapter.in.web;

import java.time.LocalDate;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmento.global.web.ApiPaths;
import com.pawmento.pet.application.port.in.AccessiblePetResult;

public record AccessiblePetResponse(Long petId, String name, String tag, String species,
        @JsonInclude(JsonInclude.Include.NON_NULL) String customSpeciesName, String mode,
        String accessRole, LocalDate birthday, Integer birthYear, Integer birthMonth, String birthPrecision, Integer ageByYear,
        PetResponse.ProfilePhoto profilePhoto) {
    static AccessiblePetResponse from(AccessiblePetResult result) {
        PetResponse.ProfilePhoto photo = null;
        if (result.profilePhotoAssetId() != null) {
            Long assetId = result.profilePhotoAssetId();
            String path = ApiPaths.V1 + "/pets/" + result.petId() + "/profile-photo/" + assetId;
            photo = new PetResponse.ProfilePhoto(assetId, path + "/content", path + "/thumbnail");
        }
        return new AccessiblePetResponse(result.petId(), result.name(), result.tag(), result.species(),
                result.customSpeciesName(), result.mode(),
                result.accessRole(), result.birthday(), result.birthYear(), result.birthMonth(), result.birthPrecision(),
                result.ageByYear(), photo);
    }
}
