package com.pawmento.pet.application.service;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.exception.InvalidPetException;
import com.pawmento.pet.application.exception.PetRegistrationConflictException;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetResult;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.pet.application.port.in.PetResult;
import com.pawmento.pet.application.port.out.AttachPetRegistrationPhotoPort;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.LockPetRegistrationPhotoPort;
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
	private final LockPetRegistrationPhotoPort lockPhoto;
	private final AttachPetRegistrationPhotoPort attachPhoto;

	@Override
	@Transactional
	public CreatePetResult create(CreatePetCommand command) {
		Long assetId = command.profilePhotoAssetId();
		if (assetId == null || assetId <= 0) {
			throw InvalidPetException.missingProfilePhoto();
		}
		Long registeredPetId = lockPhoto.lockForRegistration(command.memberId(), assetId);
		LocalDate today = PetDates.today(clock);
		if (registeredPetId != null) {
			Pet pet = loadPetPort.findById(registeredPetId)
					.filter(existing -> existing.getOwnerMemberId().equals(command.memberId()))
					.orElseThrow(PetRegistrationConflictException::new);
			return new CreatePetResult(PetResult.from(pet, today), false);
		}

		Pet pet = newPet(command, today);
		pet.changeProfilePhoto(assetId);
		Long petId = savePetPort.save(pet);
		attachPhoto.attachToNewPet(command.memberId(), assetId, petId);
		return new CreatePetResult(PetResult.from(petId, pet, today), true);
	}

	private Pet newPet(CreatePetCommand command, LocalDate today) {
		PetSpecies species = PetSpeciesParser.require(command.species());
		String tag = petTagGenerator.nextTag(command.memberId());
		return Pet.create(command.memberId(), command.name(), tag, species,
				command.birthday(), command.birthYear(), command.birthMonth(), command.birthPrecision(), today, command.customSpeciesName());
	}

}
