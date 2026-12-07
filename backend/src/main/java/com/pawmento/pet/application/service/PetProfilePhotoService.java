package com.pawmento.pet.application.service;

import java.time.Clock;
import java.time.LocalDate;

import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.exception.PetProfilePhotoNotFoundException;
import com.pawmento.pet.application.exception.PetProfilePhotoRequiredException;
import com.pawmento.pet.application.port.in.GetPetProfilePhotoUseCase;
import com.pawmento.pet.application.port.in.PetResult;
import com.pawmento.pet.application.port.in.UpdatePetProfilePhotoUseCase;
import com.pawmento.pet.application.exception.PetAccessDeniedException;
import com.pawmento.pet.application.exception.PetNotFoundException;
import com.pawmento.pet.application.port.out.LoadPetFamilyMembershipPort;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.LockPetPort;
import com.pawmento.pet.application.port.out.PetProfilePhotoMediaPort;
import com.pawmento.pet.application.port.out.SavePetPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PetProfilePhotoService implements GetPetProfilePhotoUseCase, UpdatePetProfilePhotoUseCase {
	private final Clock clock;

	private final LoadPetPort loadPet;
	private final LockPetPort lockPet;
	private final SavePetPort savePet;
	private final PetProfilePhotoMediaPort media;
	private final LoadPetFamilyMembershipPort family;

	@Override
	@Transactional
	public PetResult update(Command command) {
		var pet = PetOwnership.requireUnchangedOwnedPet(loadPet, lockPet, command.petId(), command.memberId());
		LocalDate today = PetDates.today(clock);
		Long current = pet.getProfilePhotoAssetId();
		Long requested = command.assetId();
		if (requested == null) {
			throw new PetProfilePhotoRequiredException();
		}
		if (Objects.equals(current, requested)) {
			return PetResult.from(pet, today);
		}

		List<Long> previous = current == null ? List.of() : List.of(current);
		List<Long> next = List.of(requested);
		media.lock(command.memberId(), command.petId(), previous, next);
		pet.changeProfilePhoto(requested);
		savePet.save(pet);
		media.changeReferences(command.memberId(), command.petId(), previous, next);
		return PetResult.from(pet, today);
	}

	@Override
	@Transactional(readOnly = true)
	public Photo get(Query query) {
		// 소유자와 현재 가족이 볼 수 있다. 변경·삭제는 소유자만 한다 (#916).
		// 응답은 no-store라, 가족에서 빠지면 다음 요청부터 막힌다
		var pet = loadPet.findById(query.petId()).orElseThrow(PetNotFoundException::new);
		if (!PetAccess.canAccess(pet, query.memberId(), family)) {
			throw new PetAccessDeniedException();
		}
		if (pet.getProfilePhotoAssetId() == null || !pet.getProfilePhotoAssetId().equals(query.assetId())) {
			throw new PetProfilePhotoNotFoundException();
		}
		return media.read(query.petId(), query.assetId(), query.thumbnail());
	}

}
