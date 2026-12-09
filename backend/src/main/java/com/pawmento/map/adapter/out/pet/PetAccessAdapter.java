package com.pawmento.map.adapter.out.pet;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.VerifyPetAccessPort;
import com.pawmento.map.domain.exception.GardenPetWalkException;
import com.pawmento.pet.application.port.in.GetAccessiblePetQuery;
import com.pawmento.pet.application.port.in.GetAccessiblePetUseCase;
import com.pawmento.pet.application.port.in.GetPetModeUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 반려동물의 존재와 접근 확인을 pet 도메인에 맡긴다. pet의 입력 포트만 부르고 pet의 도메인·저장소는 쓰지 않는다.
 * 보호자와 현재 가족이 산책을 시작한다 (#1121). 반려동물이 없거나 둘 다 아니면 pet이 던지는 예외가 그대로 올라간다(404, 403).
 */
@Component
@RequiredArgsConstructor
class PetAccessAdapter implements VerifyPetAccessPort {

	private static final String GARDEN = "GARDEN";

	private final GetAccessiblePetUseCase getAccessiblePetUseCase;
	private final GetPetModeUseCase getPetModeUseCase;

	@Override
	public void requireAccess(Long memberId, Long petId) {
		getAccessiblePetUseCase.get(new GetAccessiblePetQuery(memberId, petId));
	}

	@Override
	public void requireWalkable(Long petId) {
		// 잠금 뒤 DB에서 다시 읽는다. 앞선 권한 확인이 읽어 둔 반려동물은 잠금 전 값이라 먼저 커밋된 전환을 놓친다 (#979-S6).
		// 반려동물이 없어졌으면 모드를 볼 것도 없다. 없는 반려동물의 처리는 각 요청의 기존 확인에 맡긴다
		if (getPetModeUseCase.currentMode(petId).filter(GARDEN::equals).isPresent()) throw new GardenPetWalkException();
	}

}
