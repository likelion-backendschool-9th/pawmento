package com.pawmento.pet.application.port.in;

import java.time.LocalDate;

public record CreatePetCommand(
		Long memberId,
		String name,
		String species,
		String breed,
		LocalDate birthday,
		Integer birthYear,
		Integer birthMonth,
		String birthPrecision,
		String customSpeciesName) {

	public CreatePetCommand(Long memberId, String name, String species, String breed, LocalDate birthday,
			Integer birthYear, Integer birthMonth, String birthPrecision) {
		this(memberId, name, species, breed, birthday, birthYear, birthMonth, birthPrecision, null);
	}

	public CreatePetCommand(Long memberId, String name, String species, String breed, LocalDate birthday,
			Integer birthYear) {
		this(memberId, name, species, breed, birthday, birthYear, null, null);
	}

	public CreatePetCommand(Long memberId, String name, String species, String breed, LocalDate birthday) {
		this(memberId, name, species, breed, birthday, null);
	}
}
