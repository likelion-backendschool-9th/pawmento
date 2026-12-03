package com.pawmento.pet.application.port.in;

import java.time.LocalDate;

import com.pawmento.pet.domain.Pet;

public record PetResult(
		Long petId,
		String name,
		String tag,
		String species,
		String customSpeciesName,
		String breed,
		LocalDate birthday,
		String mode,
		Long profilePhotoAssetId,
		Integer birthYear,
		Integer birthMonth,
		String birthPrecision,
		Integer ageByYear) {

	public static PetResult from(Long petId, Pet pet, LocalDate today) {
		return new PetResult(petId, pet.getName(), pet.getTag(), pet.getSpecies().name(), pet.getCustomSpeciesName(),
				pet.getBreed(),
				pet.getBirthday(), pet.getMode().name(), pet.getProfilePhotoAssetId(),
				pet.effectiveBirthYear(), pet.effectiveBirthMonth(), pet.birthPrecision(), pet.ageByYear(today));
	}

	public static PetResult from(Pet pet, LocalDate today) {
		return from(pet.getId(), pet, today);
	}

}
