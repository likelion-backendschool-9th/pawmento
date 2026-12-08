package com.pawmento.pet.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.port.in.GetPetModeUseCase;
import com.pawmento.pet.application.port.out.LoadPetModePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetPetModeService implements GetPetModeUseCase {

	private final LoadPetModePort loadPetModePort;

	@Override
	@Transactional(readOnly = true)
	public Optional<String> currentMode(Long petId) {
		return loadPetModePort.loadCurrentMode(petId).map(Enum::name);
	}

}
