package com.pawmento.pet.application.port.in;

import java.time.LocalDate;

public record CreatePetCommand(
		Long memberId,
		String name,
		String species,
		LocalDate birthday,
		Integer birthYear,
		Integer birthMonth,
		String birthPrecision,
		String customSpeciesName,
		Long profilePhotoAssetId,
		// null이면 ACTIVE로 등록한다 (#888-R1)
		String mode) {

	public CreatePetCommand(Long memberId, String name, String species, LocalDate birthday, Integer birthYear,
			Integer birthMonth, String birthPrecision, String customSpeciesName, Long profilePhotoAssetId) {
		this(memberId, name, species, birthday, birthYear, birthMonth, birthPrecision, customSpeciesName,
				profilePhotoAssetId, null);
	}
}
