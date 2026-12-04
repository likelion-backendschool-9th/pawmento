package com.pawmento.pet.application.service;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.exception.PetRegistrationConflictException;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.pet.application.port.in.PetResult;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.PetProfilePhotoMediaPort;
import com.pawmento.pet.application.port.out.SavePetPort;
import com.pawmento.pet.domain.Pet;
import com.pawmento.pet.domain.PetSpecies;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CreatePetService implements CreatePetUseCase {

	private final SavePetPort savePetPort;
	private final PetTagGenerator petTagGenerator;
	private final Clock clock;
	private final LoadPetPort loadPetPort;
	private final PetProfilePhotoMediaPort profilePhoto;

	@Override
	@Transactional
	public PetResult create(CreatePetCommand command) {
		LocalDate today = PetDates.today(clock);
		Pet pet = newPet(command, today);
		Long petId = savePetPort.save(pet);
		return PetResult.from(petId, pet, today);
	}

	@Override
	@Transactional
	public RegistrationResult registerWithPhoto(CreatePetCommand command, Long assetId) {
		Long registeredPetId = profilePhoto.lockForRegistration(command.memberId(), assetId);
		LocalDate today = PetDates.today(clock);
		if (registeredPetId != null) {
			Pet pet = loadPetPort.findById(registeredPetId)
					.filter(existing -> existing.getOwnerMemberId().equals(command.memberId()))
					.orElseThrow(PetRegistrationConflictException::new);
			return new RegistrationResult(PetResult.from(pet, today), false);
		}

		Pet pet = newPet(command, today);
		pet.changeProfilePhoto(assetId);
		Long petId = savePetPort.save(pet);
		profilePhoto.attachToNewPet(command.memberId(), assetId, petId);
		return new RegistrationResult(PetResult.from(petId, pet, today), true);
	}

	private Pet newPet(CreatePetCommand command, LocalDate today) {
		PetSpecies species = PetSpeciesParser.require(command.species());
		String tag = petTagGenerator.nextTag(command.memberId());
		return Pet.create(command.memberId(), command.name(), tag, species,
				command.birthday(), command.birthYear(), command.birthMonth(), command.birthPrecision(), today, command.customSpeciesName());
	}

}
