package com.pawmento.pet.application.port.in;

import java.time.LocalDate;

public record EditPetCommand(
		Long memberId,
		Long petId,
		String name,
		String species,
		LocalDate birthday,
		Integer birthYear,
		Integer birthMonth,
		String birthPrecision,
		String customSpeciesName) {

	public EditPetCommand(Long memberId, Long petId, String name, String species, LocalDate birthday,
			Integer birthYear, Integer birthMonth, String birthPrecision) {
		this(memberId, petId, name, species, birthday, birthYear, birthMonth, birthPrecision, null);
	}

	public EditPetCommand(Long memberId, Long petId, String name, String species, LocalDate birthday,
			Integer birthYear) {
		this(memberId, petId, name, species, birthday, birthYear, null, null);
	}

	public EditPetCommand(Long memberId, Long petId, String name, String species, LocalDate birthday) {
		this(memberId, petId, name, species, birthday, null);
	}
}
