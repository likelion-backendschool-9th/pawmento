package com.pawmento.pet.application.service;

import com.pawmento.pet.application.exception.InvalidPetException;
import com.pawmento.pet.domain.PetSpecies;

final class PetSpeciesParser {

	private PetSpeciesParser() {
	}

	static PetSpecies require(String species) {
		try {
			if (species != null) {
				PetSpecies selected = PetSpecies.valueOf(species);
				if (selected != PetSpecies.OTHER) {
					return selected;
				}
			}
		} catch (IllegalArgumentException e) {
			throw InvalidPetException.invalidSpecies();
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
