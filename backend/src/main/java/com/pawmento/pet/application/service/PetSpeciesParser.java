package com.pawmento.pet.application.service;

import com.pawmento.pet.application.exception.InvalidPetException;
import com.pawmento.pet.domain.PetSpecies;

final class PetSpeciesParser {

	private PetSpeciesParser() {
	}

	static PetSpecies require(String species) {
		// 새 종류는 먼저 조회에서 읽을 수 있게 하고, 저장 요청은 기존 종류만 받는다.
		if ("DOG".equals(species) || "CAT".equals(species) || "OTHER".equals(species)) {
			return PetSpecies.valueOf(species);
		}
		throw InvalidPetException.invalidSpecies();
	}

	static PetSpecies optional(String species) {
		if (species == null) {
			return null;
		}
		return require(species);
	}

}
