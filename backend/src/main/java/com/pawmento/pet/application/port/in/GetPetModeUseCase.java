package com.pawmento.pet.application.port.in;

import java.util.Optional;

// 지금 커밋된 반려동물 모드를 DB에서 바로 읽는다. 같은 트랜잭션에서 앞서 읽은 반려동물이 있어도 그 값을 쓰지 않는다 (#979-S6)
public interface GetPetModeUseCase {

	Optional<String> currentMode(Long petId);

}
