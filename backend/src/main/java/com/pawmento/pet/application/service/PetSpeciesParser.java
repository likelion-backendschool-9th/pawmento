package com.pawmento.pet.application.service;

import com.pawmento.pet.application.exception.InvalidPetException;
import com.pawmento.pet.domain.PetSpecies;

final class PetSpeciesParser {

	private PetSpeciesParser() {
	}

	static PetSpecies require(String species) {
		// The read model accepts the new types before clients can write them.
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
