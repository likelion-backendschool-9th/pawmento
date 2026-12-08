package com.pawmento.pet.application.port.in;

import java.time.LocalDate;
import com.pawmento.pet.domain.Pet;

public record AccessiblePetResult(Long petId, String name, String tag, String species, String customSpeciesName,
        String mode,
        String accessRole, LocalDate birthday, Integer birthYear, Integer birthMonth, String birthPrecision,
        Integer ageByYear, Long profilePhotoAssetId) {
    public static AccessiblePetResult from(Pet pet, Long memberId, LocalDate today) {
        boolean owner = pet.getOwnerMemberId().equals(memberId);
        return new AccessiblePetResult(pet.getId(), pet.getName(), pet.getTag(), pet.getSpecies().name(),
                pet.getCustomSpeciesName(),
                pet.getMode().name(), owner ? "OWNER" : "FAMILY", pet.getBirthday(), pet.effectiveBirthYear(),
                pet.effectiveBirthMonth(), pet.birthPrecision(), pet.ageByYear(today),
                // 가족도 프로필 사진을 본다. 사진 파일 열람도 현재 가족에게 열려 있다 (#916)
                pet.getProfilePhotoAssetId());
    }
}
