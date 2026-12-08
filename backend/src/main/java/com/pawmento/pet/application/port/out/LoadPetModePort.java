package com.pawmento.pet.application.port.out;

import java.util.Optional;

import com.pawmento.pet.domain.PetMode;

public interface LoadPetModePort {

	// 영속성 컨텍스트에 있는 반려동물이 아니라 DB의 값을 읽는다
	Optional<PetMode> loadCurrentMode(Long petId);

}
