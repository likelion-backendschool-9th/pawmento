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
		Long profilePhotoAssetId) {
}
