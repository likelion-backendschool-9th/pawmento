package com.pawmento.pet.application.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.exception.PetWalkInProgressException;
import com.pawmento.pet.application.port.in.ChangePetModeCommand;
import com.pawmento.pet.application.port.in.ChangePetModeUseCase;
import com.pawmento.pet.application.port.in.PetResult;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.PetOpenWalkPort;
import com.pawmento.pet.application.port.out.SavePetPort;
import com.pawmento.pet.domain.Pet;
import com.pawmento.pet.domain.PetMode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ChangePetModeService implements ChangePetModeUseCase {
	private final Clock clock;

	private final LoadPetPort loadPetPort;
	private final SavePetPort savePetPort;
	private final PetOpenWalkPort petOpenWalkPort;

	@Override
	@Transactional
	public PetResult changeMode(ChangePetModeCommand command) {
		Pet pet = PetOwnership.requireOwnedPet(loadPetPort, command.petId(), command.memberId());
		PetMode mode = PetModeParser.require(command.mode());
		// 산책 중에는 기억의 정원으로 바꾸지 않는다. 산책 시작과 같은 잠금을 잡고 보므로 둘이 엇갈리지 않는다 (#979-S5, S6)
		if (mode == PetMode.GARDEN && pet.getMode() != PetMode.GARDEN && petOpenWalkPort.lockAndHasOpenWalk(pet.getId())) {
			throw new PetWalkInProgressException();
		}
		pet.changeMode(mode);
		savePetPort.save(pet);
		return PetResult.from(pet, PetDates.today(clock));
	}

}
